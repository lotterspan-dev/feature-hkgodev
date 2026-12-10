package com.shopflow.inventory.support;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.shopflow.common.id.UuidV7;

/** Đọc và chuẩn bị dữ liệu bằng SQL thuần, độc lập với code đang test. */
public final class StockProbe {

    public record Level(int onHand, int reserved, long version) {
        public int available() {
            return onHand - reserved;
        }
    }

    private final JdbcClient jdbc;

    public StockProbe(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID item(int onHand) {
        UUID id = UuidV7.generate();
        jdbc.sql("INSERT INTO inventory_items (variant_id, sku, on_hand, reserved, version, created_at, updated_at) "
                        + "VALUES (:id, :sku, :onHand, 0, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))")
                .param("id", id.toString()).param("sku", "T-" + id.toString().substring(24).toUpperCase())
                .param("onHand", onHand).update();
        return id;
    }

    public Level level(UUID variantId) {
        return jdbc.sql("SELECT on_hand, reserved, version FROM inventory_items WHERE variant_id = :id")
                .param("id", variantId.toString())
                .query((rs, n) -> new Level(rs.getInt(1), rs.getInt(2), rs.getLong(3))).single();
    }

    public int count(String table, String column, UUID value) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :v")
                .param("v", value.toString()).query(Integer.class).single();
    }

    public String reservationStatus(UUID orderId) {
        return jdbc.sql("SELECT CONCAT(status, '/', COALESCE(release_reason, '-')) FROM reservations WHERE order_id = :o")
                .param("o", orderId.toString()).query(String.class).optional().orElse("none");
    }

    /** Sổ kho khớp số tồn: on_hand = ΣRECEIPT + ΣADJUST − ΣCOMMIT, reserved = ΣRESERVE − ΣRELEASE − ΣCOMMIT. */
    public Level ledger(UUID variantId, int initialOnHand) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(CASE type WHEN 'RECEIPT' THEN quantity WHEN 'ADJUST' THEN quantity
                                               WHEN 'COMMIT' THEN -quantity ELSE 0 END), 0),
                       COALESCE(SUM(CASE type WHEN 'RESERVE' THEN quantity WHEN 'RELEASE' THEN -quantity
                                               WHEN 'COMMIT' THEN -quantity ELSE 0 END), 0)
                FROM stock_movements WHERE variant_id = :id""")
                .param("id", variantId.toString())
                .query((rs, n) -> new Level(initialOnHand + rs.getInt(1), rs.getInt(2), -1)).single();
    }
}
