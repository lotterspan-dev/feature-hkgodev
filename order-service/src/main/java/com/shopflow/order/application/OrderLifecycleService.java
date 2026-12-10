package com.shopflow.order.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.domain.CancelReason;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.port.Orders;

/**
 * Hủy đơn (FR-09, BR-06, 7.2) và xác nhận giao (FR-11, BR-07). Dòng đơn bị khóa trong transaction nên
 * hủy và thanh toán cùng lúc không chồng lên nhau.
 */
@Service
public class OrderLifecycleService {

    private final Orders orders;
    private final PaymentService payments;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrderLifecycleService(Orders orders, PaymentService payments, ApplicationEventPublisher events,
            Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.events = events;
        this.clock = clock;
    }

    /**
     * PENDING/RESERVED: sang CANCELLED, listener gửi ReleaseReservation. PAID: hoàn tiền (dòng REFUNDED) rồi
     * mới hủy; inventory cộng lại on_hand. SHIPPED: 409. ADMIN hủy đơn của người khác phải ghi lý do.
     *
     * @param note lý do tự do, bắt buộc khi ADMIN hủy đơn không phải của mình
     */
    @Transactional
    @Audited(action = "ORDER_CANCEL", resourceType = "ORDER")
    public Order cancel(UUID orderId, Caller caller, String note) {
        Order order = orders.lock(orderId)
                .filter(o -> caller.admin() || o.isOwnedBy(caller.id()))
                .orElseThrow(() -> OrderQueryService.notFound(orderId));
        boolean byAdmin = caller.admin() && !order.isOwnedBy(caller.id());
        if (byAdmin && (note == null || note.isBlank())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Admin cancel without reason",
                    java.util.List.of(new FieldViolation("reason", "validation.reason.required")));
        }
        order.status().requireMoveTo(OrderStatus.CANCELLED);
        Instant now = clock.instant();
        if (order.status() == OrderStatus.PAID) {
            payments.refundIfPaid(order, now);
        }
        var change = order.cancel(byAdmin ? CancelReason.ADMIN_CANCELLED : CancelReason.CUSTOMER_CANCELLED,
                note == null || note.isBlank() ? null : note.strip(), now);
        orders.update(change.order());
        events.publishEvent(change);
        return change.order();
    }

    /** Chỉ ADMIN (kiểm ở tầng bảo mật); chỉ PAID → SHIPPED. */
    @Transactional
    @Audited(action = "ORDER_SHIP", resourceType = "ORDER")
    public Order ship(UUID orderId) {
        Order order = orders.lock(orderId).orElseThrow(() -> OrderQueryService.notFound(orderId));
        var change = order.ship(clock.instant());
        orders.update(change.order());
        events.publishEvent(change);
        return change.order();
    }
}
