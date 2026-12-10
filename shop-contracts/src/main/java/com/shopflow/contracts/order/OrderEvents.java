package com.shopflow.contracts.order;

import java.time.Instant;
import java.util.UUID;

/** Sự kiện của order-service, topic {@code order.events}, khóa Kafka {@code orderId} (14.2, 14.5). */
public final class OrderEvents {

    private OrderEvents() {
    }

    public record OrderPaid(UUID orderId, UUID customerId, long totalVnd, Instant paidAt) {
        public static final String TYPE = "OrderPaid";
    }

    /** @param reason mã {@code cancel_reason}; {@code refunded} = đã hoàn tiền giả lập */
    public record OrderCancelled(UUID orderId, String reason, boolean refunded) {
        public static final String TYPE = "OrderCancelled";
    }

    public record OrderShipped(UUID orderId, Instant shippedAt) {
        public static final String TYPE = "OrderShipped";
    }
}
