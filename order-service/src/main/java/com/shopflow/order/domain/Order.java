package com.shopflow.order.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/**
 * Đơn hàng (4.4, 5.4). Bất biến: total = subtotal - discount, không số nào âm; trạng thái chỉ đổi qua
 * các method dưới đây, mỗi method trả {@link OrderStatusChanged} mang đơn mới (record không đổi được).
 *
 * @param version giá trị {@code orders.version} lúc đọc; persistence dùng để chống ghi đè
 */
public record Order(
        UUID id,
        UUID customerId,
        OrderStatus status,
        List<OrderItem> items,
        Money subtotal,
        Money discount,
        Money total,
        String promoCode,
        UUID idempotencyKey,
        String requestHash,
        ShippingInfo shipping,
        String locale,
        Instant expiresAt,
        CancelReason cancelReason,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public Order {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(shipping, "shipping");
        items = List.copyOf(items);
        if (items.isEmpty() || items.size() > OrderLine.MAX_LINES) {
            throw new IllegalArgumentException("order must have 1.." + OrderLine.MAX_LINES + " items");
        }
        if (!total.equals(subtotal.minus(discount))) {
            throw new IllegalArgumentException("total must equal subtotal - discount");
        }
        if ((status == OrderStatus.CANCELLED) != (cancelReason != null)) {
            throw new IllegalArgumentException("cancelReason is required exactly when CANCELLED");
        }
    }

    /** Tạo đơn PENDING (7.1 pha 1). Kiểm lại BR-01 trên dòng đã chụp giá. */
    public static OrderStatusChanged place(UUID id, UUID customerId, List<OrderItem> items, Money discount,
            String promoCode, UUID idempotencyKey, String requestHash, ShippingInfo shipping, String locale,
            Instant now) {
        OrderLine.check(items.stream().map(i -> new OrderLine(i.variantId(), i.quantity())).toList());
        Money subtotal = items.stream().map(OrderItem::lineTotal).reduce(Money.ZERO, Money::plus);
        Money appliedDiscount = discount.min(subtotal);
        var order = new Order(id, customerId, OrderStatus.PENDING, items, subtotal, appliedDiscount,
                subtotal.minus(appliedDiscount), promoCode, idempotencyKey, requestHash, shipping, locale, null,
                null, 0, now, now);
        return new OrderStatusChanged(order, null, null, now);
    }

    /** Nhận StockReserved: PENDING → RESERVED, hạn thanh toán là hạn giữ hàng. */
    public OrderStatusChanged reserve(Instant reservationExpiresAt, Instant now) {
        status.requireMoveTo(OrderStatus.RESERVED);
        return change(OrderStatus.RESERVED, reservationExpiresAt, null, null, now);
    }

    /**
     * Kiểm điều kiện thanh toán (BR-05): đơn RESERVED và {@code now < expires_at}.
     *
     * @throws DomainException ILLEGAL_STATE_TRANSITION hoặc RESERVATION_EXPIRED (cả hai 409)
     */
    public void checkPayable(Instant now) {
        if (status != OrderStatus.RESERVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Order " + id + " is " + status + ", not payable");
        }
        if (expiresAt == null || !now.isBefore(expiresAt)) {
            throw new DomainException(ErrorCode.RESERVATION_EXPIRED, "Reservation of order " + id + " expired");
        }
    }

    /** Thanh toán được chấp nhận: RESERVED → PAID. */
    public OrderStatusChanged pay(Instant now) {
        checkPayable(now);
        return change(OrderStatus.PAID, expiresAt, null, null, now);
    }

    public OrderStatusChanged cancel(CancelReason reason, String note, Instant now) {
        Objects.requireNonNull(reason, "reason");
        status.requireMoveTo(OrderStatus.CANCELLED);
        return change(OrderStatus.CANCELLED, expiresAt, reason, note, now);
    }

    public OrderStatusChanged ship(Instant now) {
        status.requireMoveTo(OrderStatus.SHIPPED);
        return change(OrderStatus.SHIPPED, expiresAt, null, null, now);
    }

    public boolean isOwnedBy(UUID callerId) {
        return customerId.equals(callerId);
    }

    private OrderStatusChanged change(OrderStatus to, Instant newExpiresAt, CancelReason reason, String note,
            Instant now) {
        var next = new Order(id, customerId, to, items, subtotal, discount, total, promoCode, idempotencyKey,
                requestHash, shipping, locale, newExpiresAt, reason, version, createdAt, now);
        return new OrderStatusChanged(next, status, note, now);
    }
}
