package com.shopflow.order.application;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.shopflow.contracts.inventory.ReservationCommands.CommitReservation;
import com.shopflow.contracts.inventory.ReservationCommands.Line;
import com.shopflow.contracts.inventory.ReservationCommands.ReleaseReservation;
import com.shopflow.contracts.inventory.ReservationCommands.ReserveStock;
import com.shopflow.contracts.order.OrderEvents.OrderCancelled;
import com.shopflow.contracts.order.OrderEvents.OrderPaid;
import com.shopflow.contracts.order.OrderEvents.OrderShipped;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.OrderStatusChanged;
import com.shopflow.order.domain.port.OrderEventPublisher;
import com.shopflow.order.domain.port.Orders;

/**
 * Observer (T06.3): mỗi lần đơn đổi trạng thái ghi đúng một dòng order_status_history và các message
 * outbox của bước saga tiếp theo (7.1, 7.2, 8.4). Listener đồng bộ nên chạy trong transaction của nơi
 * phát sự kiện: rollback thì không còn dòng lịch sử hay outbox nào.
 */
@Component
public class OrderStatusListener {

    private final Orders orders;
    private final OrderEventPublisher outbox;
    private final long reservationTtlSeconds;

    public OrderStatusListener(Orders orders, OrderEventPublisher outbox,
            @Value("${reservation.ttl:15m}") Duration reservationTtl) {
        this.orders = orders;
        this.outbox = outbox;
        this.reservationTtlSeconds = reservationTtl.toSeconds();
    }

    @EventListener
    public void on(OrderStatusChanged change) {
        orders.appendHistory(change);
        Order order = change.order();
        switch (change.to()) {
            case PENDING -> outbox.publish(order.id(), ReserveStock.TYPE, new ReserveStock(order.id(),
                    order.items().stream().map(i -> new Line(i.variantId(), i.quantity())).toList(),
                    reservationTtlSeconds));
            case RESERVED -> {
                // Không có lệnh mới: chờ khách thanh toán.
            }
            case PAID -> {
                outbox.publish(order.id(), CommitReservation.TYPE, new CommitReservation(order.id()));
                outbox.publish(order.id(), OrderPaid.TYPE,
                        new OrderPaid(order.id(), order.customerId(), order.total().vnd(), change.at()));
            }
            case SHIPPED -> outbox.publish(order.id(), OrderShipped.TYPE, new OrderShipped(order.id(), change.at()));
            case CANCELLED -> {
                if (order.cancelReason().requiresStockRelease()) {
                    outbox.publish(order.id(), ReleaseReservation.TYPE,
                            new ReleaseReservation(order.id(), order.cancelReason().name()));
                }
                outbox.publish(order.id(), OrderCancelled.TYPE, new OrderCancelled(order.id(),
                        order.cancelReason().name(), change.from() == OrderStatus.PAID));
            }
        }
    }
}
