package com.shopflow.order.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.messaging.MessageEnvelopes.Incoming;
import com.shopflow.common.messaging.ProcessedMessages;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationCommitFailed;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationCommitted;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationReleased;
import com.shopflow.contracts.inventory.ReservationEvents.StockReservationFailed;
import com.shopflow.contracts.inventory.ReservationEvents.StockReserved;
import com.shopflow.order.domain.CancelReason;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.OrderStatusChanged;
import com.shopflow.order.domain.port.Orders;

/**
 * Điều phối saga (8.4): trạng thái đơn là trạng thái saga. Mỗi sự kiện từ inventory xử lý trong một
 * transaction cùng processed_messages; sự kiện đến muộn hoặc không còn hợp với trạng thái đơn thì bỏ qua,
 * nên gửi trùng không làm đổi trạng thái lần thứ hai.
 *
 * <ul>
 * <li>StockReserved: PENDING → RESERVED, hạn thanh toán = hạn giữ hàng.</li>
 * <li>StockReservationFailed: PENDING → CANCELLED (OUT_OF_STOCK).</li>
 * <li>ReservationReleased do hết hạn: RESERVED → CANCELLED (RESERVATION_EXPIRED). Nếu đơn đã PAID thì chờ
 * ReservationCommitFailed (inventory là bên quyết định).</li>
 * <li>ReservationCommitFailed: PAID → hoàn tiền, CANCELLED (COMMIT_FAILED).</li>
 * </ul>
 */
@Service
public class OrderSagaCoordinator {

    private static final Logger log = LoggerFactory.getLogger(OrderSagaCoordinator.class);

    private final Orders orders;
    private final PaymentService payments;
    private final ProcessedMessages processed;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrderSagaCoordinator(Orders orders, PaymentService payments, ProcessedMessages processed,
            ApplicationEventPublisher events, Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.processed = processed;
        this.events = events;
        this.clock = clock;
    }

    /** @throws ProcessedMessages.AlreadyProcessedException message đã xử lý; transaction rollback, không đổi gì */
    @Transactional
    public void handle(Incoming message) {
        if (!processed.markProcessed(message.messageId())) {
            throw new ProcessedMessages.AlreadyProcessedException(message.messageId());
        }
        Instant now = clock.instant();
        switch (message.type()) {
            case StockReserved.TYPE -> {
                var event = message.payload(StockReserved.class);
                whenStatus(event.orderId(), OrderStatus.PENDING, message, o -> o.reserve(event.expiresAt(), now));
            }
            case StockReservationFailed.TYPE -> {
                var event = message.payload(StockReservationFailed.class);
                whenStatus(event.orderId(), OrderStatus.PENDING, message,
                        o -> o.cancel(CancelReason.OUT_OF_STOCK, null, now));
            }
            case ReservationReleased.TYPE -> {
                var event = message.payload(ReservationReleased.class);
                if (CancelReason.RESERVATION_EXPIRED.name().equals(event.reason())) {
                    whenStatus(event.orderId(), OrderStatus.RESERVED, message,
                            o -> o.cancel(CancelReason.RESERVATION_EXPIRED, null, now));
                }
            }
            case ReservationCommitFailed.TYPE -> {
                var event = message.payload(ReservationCommitFailed.class);
                whenStatus(event.orderId(), OrderStatus.PAID, message, o -> {
                    payments.refundIfPaid(o, now);
                    return o.cancel(CancelReason.COMMIT_FAILED, event.cause(), now);
                });
            }
            case ReservationCommitted.TYPE -> log.debug("Reservation committed for order {}",
                    message.payload(ReservationCommitted.class).orderId());
            default -> {
                // StockLevelChanged và loại khác trên inventory.events: order không cần.
            }
        }
    }

    private void whenStatus(UUID orderId, OrderStatus expected, Incoming message,
            java.util.function.Function<Order, OrderStatusChanged> step) {
        var order = orders.lock(orderId);
        if (order.isEmpty() || order.get().status() != expected) {
            log.info("Ignoring {} for order {} in status {}", message.type(), orderId,
                    order.map(o -> o.status().name()).orElse("MISSING"));
            return;
        }
        OrderStatusChanged change = step.apply(order.get());
        orders.update(change.order());
        events.publishEvent(change);
    }
}
