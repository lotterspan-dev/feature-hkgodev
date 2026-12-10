package com.shopflow.order.domain.port;

import java.util.UUID;

/**
 * Ghi message (record trong shop-contracts) vào outbox trong transaction hiện tại (8.2). Khóa Kafka là
 * {@code aggregateId} (orderId, C8); topic suy ra từ {@code type}.
 */
public interface OrderEventPublisher {

    void publish(UUID aggregateId, String type, Object payload);
}
