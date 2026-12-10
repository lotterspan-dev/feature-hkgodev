package com.shopflow.order.domain;

import java.time.Instant;

/**
 * Sự kiện domain: đơn vừa đổi trạng thái (T06.3). {@code order} là trạng thái sau khi đổi;
 * {@code from} là null khi đơn vừa được tạo. Listener ghi order_status_history và outbox trong
 * cùng transaction.
 *
 * @param note lý do tự do (ADMIN hủy đơn phải ghi), có thể null
 */
public record OrderStatusChanged(Order order, OrderStatus from, String note, Instant at) {

    public OrderStatus to() {
        return order.status();
    }
}
