package com.shopflow.inventory.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.LocalMariaDbConfiguration;
import com.shopflow.inventory.application.ReservationService;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReserveResult;

/** T03.2, tiêu chí FR-05 (Detail Design 2.4) chạy đầu-cuối trên MariaDB thật. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(LocalMariaDbConfiguration.class)
@org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
class StockAdminIT {

    @Autowired MockMvc mvc;
    @Autowired ReservationService reservations;
    @Autowired JdbcClient jdbc;

    private void receipt(UUID variantId, int quantity) throws Exception {
        mvc.perform(post("/inventory/" + variantId + "/receipts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":" + quantity + ",\"sku\":\"SF-FR05-A\"}"))
                .andExpect(status().isOk());
    }

    private int count(String table, UUID variantId, String column) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :id")
                .param("id", variantId.toString()).query(Integer.class).single();
    }

    @Test
    void fr05ReceiptAndAdjustment() throws Exception {
        // Biến thể A có on_hand 5, reserved 3
        UUID a = UuidV7.generate();
        receipt(a, 5);
        assertThat(reservations.reserve(UuidV7.generate(), List.of(new ReservationLine(a, 3))))
                .isInstanceOf(ReserveResult.Reserved.class);
        int movementsBefore = count("stock_movements", a, "variant_id");
        int outboxBefore = count("outbox_events", a, "aggregate_id");

        // Nhập kho 10: on_hand = 15 và có một dòng trong stock_movements
        receipt(a, 10);
        mvc.perform(get("/inventory/" + a))
                .andExpect(jsonPath("$.onHand").value(15))
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(12));
        assertThat(count("stock_movements", a, "variant_id")).isEqualTo(movementsBefore + 1);
        assertThat(jdbc.sql("SELECT type, quantity FROM stock_movements WHERE variant_id = :id AND type = 'RECEIPT' AND quantity = 10")
                .param("id", a.toString()).query((rs, n) -> rs.getString(1) + ":" + rs.getInt(2)).single())
                .isEqualTo("RECEIPT:10");
        assertThat(count("outbox_events", a, "aggregate_id")).as("StockLevelChanged").isEqualTo(outboxBefore + 1);
        String payload = jdbc.sql("SELECT payload FROM outbox_events WHERE aggregate_id = :id ORDER BY created_at DESC, id DESC LIMIT 1")
                .param("id", a.toString()).query(String.class).single();
        assertThat(payload).contains("\"onHand\":15", "\"reserved\":3", "\"available\":12");
        long version = jdbc.sql("SELECT version FROM inventory_items WHERE variant_id = :id")
                .param("id", a.toString()).query(Long.class).single();

        // Điều chỉnh về 2 bị từ chối vì nhỏ hơn reserved, tồn không đổi
        adjust(a, 2, version).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("newOnHand"));
        mvc.perform(get("/inventory/" + a)).andExpect(jsonPath("$.onHand").value(15))
                .andExpect(jsonPath("$.version").value(version));

        // Điều chỉnh trên phiên bản cũ trả 409 VERSION_CONFLICT
        adjust(a, 12, version - 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));

        // Điều chỉnh đúng phiên bản: on_hand = 12, movement ADJUST -3 kèm lý do
        adjust(a, 12, version).andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(12))
                .andExpect(jsonPath("$.version").value(version + 1));
        assertThat(jdbc.sql("SELECT CONCAT(type, ':', quantity, ':', ref) FROM stock_movements "
                        + "WHERE variant_id = :id AND type = 'ADJUST'")
                .param("id", a.toString()).query(String.class).single()).isEqualTo("ADJUST:-3:kiểm kê cuối tháng");

        // Phiên bản vừa dùng giờ đã cũ
        adjust(a, 11, version).andExpect(status().isConflict());
    }

    @Test
    void reservationLookupForInvestigation() throws Exception {
        UUID a = UuidV7.generate();
        receipt(a, 4);
        UUID orderId = UuidV7.generate();
        reservations.reserve(orderId, List.of(new ReservationLine(a, 2)));

        mvc.perform(get("/reservations/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.lines[0].variantId").value(a.toString()))
                .andExpect(jsonPath("$.lines[0].quantity").value(2));
        mvc.perform(get("/reservations/" + UuidV7.generate())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private org.springframework.test.web.servlet.ResultActions adjust(UUID id, int newOnHand, long version)
            throws Exception {
        return mvc.perform(post("/inventory/" + id + "/adjustments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"newOnHand\":" + newOnHand + ",\"reason\":\"kiểm kê cuối tháng\",\"version\":" + version + "}"));
    }
}
