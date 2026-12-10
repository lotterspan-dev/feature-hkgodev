package com.shopflow.inventory.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.inventory.application.StockAdminService;
import com.shopflow.inventory.domain.InventoryItem;

/** T03.2: validate theo 6.6 và lỗi problem+json có code (6.5, 6.7). */
@WebMvcTest(StockAdminController.class)
@org.springframework.context.annotation.Import({ApiConfiguration.class,
        com.shopflow.inventory.infrastructure.security.SecurityConfiguration.class})
@org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
class StockAdminControllerTest {

    private static final UUID ID = UUID.fromString("01938000-0000-7000-8003-000000000003");

    @Autowired MockMvc mvc;
    @MockitoBean StockAdminService service;

    private org.springframework.test.web.servlet.ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void receiptReturnsNewLevels() throws Exception {
        given(service.receive(ID, "SF-001-L", 10)).willReturn(new InventoryItem(ID, "SF-001-L", 15, 3, 4));

        postJson("/inventory/" + ID + "/receipts", "{\"quantity\":10,\"sku\":\"SF-001-L\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(15))
                .andExpect(jsonPath("$.reserved").value(3))
                .andExpect(jsonPath("$.available").value(12))
                .andExpect(jsonPath("$.version").value(4));
    }

    @Test
    void receiptQuantityOutsideOneTo100000IsRejected() throws Exception {
        for (String qty : new String[] {"0", "100001", "-5", "null"}) {
            postJson("/inventory/" + ID + "/receipts", "{\"quantity\":" + qty + ",\"sku\":\"SF-001-L\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty())
                    .andExpect(jsonPath("$.errors[0].field").value("quantity"));
        }
        verifyNoInteractions(service);
    }

    @Test
    void receiptBoundariesAreAccepted() throws Exception {
        given(service.receive(eq(ID), anyString(), anyInt())).willReturn(new InventoryItem(ID, "SF-001-L", 1, 0, 0));
        postJson("/inventory/" + ID + "/receipts", "{\"quantity\":1,\"sku\":\"SF-001-L\"}").andExpect(status().isOk());
        postJson("/inventory/" + ID + "/receipts", "{\"quantity\":100000,\"sku\":\"SF-001-L\"}").andExpect(status().isOk());
    }

    @Test
    void lowercaseSkuIsRejected() throws Exception {
        postJson("/inventory/" + ID + "/receipts", "{\"quantity\":1,\"sku\":\"sf-001-l\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sku"));
    }

    @Test
    void adjustmentNeedsReasonAndNonNegativeOnHandAndVersion() throws Exception {
        postJson("/inventory/" + ID + "/adjustments", "{\"newOnHand\":-1,\"reason\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3));
        postJson("/inventory/" + ID + "/adjustments",
                "{\"newOnHand\":1,\"reason\":\"" + "x".repeat(201) + "\",\"version\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
        verifyNoInteractions(service);
    }

    @Test
    void validationMessagesFollowAcceptLanguage() throws Exception {
        mvc.perform(post("/inventory/" + ID + "/receipts").contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "en").content("{\"quantity\":0,\"sku\":\"SF-001-L\"}"))
                .andExpect(jsonPath("$.title").value("Invalid data"))
                .andExpect(jsonPath("$.errors[0].message").value("Receipt quantity must be between 1 and 100,000"));
        mvc.perform(post("/inventory/" + ID + "/receipts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0,\"sku\":\"SF-001-L\"}"))
                .andExpect(jsonPath("$.title").value("Dữ liệu không hợp lệ"));
        mvc.perform(post("/inventory/" + ID + "/receipts").contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "fr-FR").content("{\"quantity\":0,\"sku\":\"SF-001-L\"}"))
                .andExpect(jsonPath("$.title").value("Dữ liệu không hợp lệ"));
    }

    @Test
    void versionConflictIs409() throws Exception {
        given(service.adjust(eq(ID), anyInt(), anyString(), anyLong()))
                .willThrow(new DomainException(ErrorCode.VERSION_CONFLICT, "stale"));

        postJson("/inventory/" + ID + "/adjustments", "{\"newOnHand\":4,\"reason\":\"kiểm kê\",\"version\":1}")
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void businessRuleViolationCarriesFieldErrors() throws Exception {
        given(service.adjust(any(), anyInt(), anyString(), anyLong())).willThrow(new DomainException(
                ErrorCode.VALIDATION_FAILED, "below reserved",
                java.util.List.of(new DomainException.FieldViolation("newOnHand", "validation.newOnHand.belowReserved"))));

        postJson("/inventory/" + ID + "/adjustments", "{\"newOnHand\":2,\"reason\":\"kiểm kê\",\"version\":1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newOnHand"))
                .andExpect(jsonPath("$.errors[0].message").value("Tồn mới không được nhỏ hơn số đang giữ cho đơn hàng"));
    }

    @Test
    void unknownItemIs404AndBadUuidIs400() throws Exception {
        given(service.get(ID)).willThrow(new DomainException(ErrorCode.NOT_FOUND, "none"));

        mvc.perform(get("/inventory/" + ID)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/inventory/not-a-uuid")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("variantId"));
    }

    @Test
    void malformedJsonAndWrongMethodKeepTheirStatusAndHaveACode() throws Exception {
        postJson("/inventory/" + ID + "/receipts", "{not json")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/inventory/" + ID))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").exists());
    }

    @Test
    void unexpectedErrorsHideDetails() throws Exception {
        given(service.get(ID)).willThrow(new IllegalStateException("secret internals"));

        mvc.perform(get("/inventory/" + ID)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))));
    }
}
