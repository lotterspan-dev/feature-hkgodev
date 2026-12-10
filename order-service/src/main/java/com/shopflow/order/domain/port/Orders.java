package com.shopflow.order.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.OrderStatusChanged;
import com.shopflow.order.domain.PageResult;

/** Kho đơn hàng (orders, order_items, order_status_history). */
public interface Orders {

    Optional<Order> find(UUID orderId);

    /** Đọc và khóa dòng đơn tới hết transaction ({@code SELECT ... FOR UPDATE}). */
    Optional<Order> lock(UUID orderId);

    Optional<Order> findByIdempotencyKey(UUID customerId, UUID idempotencyKey);

    /** @throws DuplicateOrderException khi trùng (customer_id, idempotency_key) */
    void insert(Order order);

    /** Ghi trạng thái mới; đơn phải còn đúng {@code version} đã đọc (khóa lạc quan). */
    void update(Order order);

    void appendHistory(OrderStatusChanged change);

    /** Đơn của một khách, mới nhất trước, kèm dòng đơn (không N+1, P3). */
    PageResult<Order> findByCustomer(UUID customerId, int page, int size);

    /** Mọi đơn cho ADMIN, lọc theo trạng thái nếu có, mới nhất trước. */
    PageResult<Order> findAll(OrderStatus status, int page, int size);

    final class DuplicateOrderException extends RuntimeException {
        public DuplicateOrderException(Throwable cause) {
            super("Duplicate (customer_id, idempotency_key)", cause);
        }
    }
}
