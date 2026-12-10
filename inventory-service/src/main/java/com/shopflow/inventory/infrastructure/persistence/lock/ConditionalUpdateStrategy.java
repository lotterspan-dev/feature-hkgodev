package com.shopflow.inventory.infrastructure.persistence.lock;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.shopflow.inventory.domain.port.StockReservationStrategy;

/**
 * Mặc định (8.1, ADR 0004): một câu UPDATE có điều kiện, không đọc trước. InnoDB khóa dòng khi UPDATE
 * và đánh giá lại WHERE trên bản mới nhất sau khi chờ khóa, nên hai giao dịch không thể cùng thấy
 * "còn đủ" rồi cùng trừ. Hai chiến lược so sánh ở T04.4 (pessimistic, optimistic) đã xóa 2026-12-08;
 * kết quả so sánh ở ADR 0004.
 */
@Component
public class ConditionalUpdateStrategy implements StockReservationStrategy {

    private final JdbcClient jdbc;

    public ConditionalUpdateStrategy(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean tryReserve(UUID variantId, int quantity, Instant now) {
        return jdbc.sql("""
                UPDATE inventory_items
                SET reserved = reserved + :qty, version = version + 1, updated_at = :now
                WHERE variant_id = :id AND on_hand - reserved >= :qty""")
                .param("id", variantId.toString()).param("qty", quantity)
                .param("now", LocalDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }
}
