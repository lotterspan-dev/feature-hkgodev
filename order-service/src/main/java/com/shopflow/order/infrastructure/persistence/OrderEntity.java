package com.shopflow.order.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.shopflow.order.domain.CancelReason;
import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.ShippingInfo;

/**
 * Bảng {@code orders}. Dòng đơn không map thành collection: đọc bằng một câu
 * {@code WHERE order_id IN (...)} cho cả trang (P3, không N+1).
 */
@Entity
@Table(name = "orders")
public class OrderEntity {

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, length = 12)
    private String status;

    @Column(name = "subtotal_vnd", nullable = false, updatable = false)
    private long subtotalVnd;

    @Column(name = "discount_vnd", nullable = false, updatable = false)
    private long discountVnd;

    @Column(name = "total_vnd", nullable = false, updatable = false)
    private long totalVnd;

    @Column(name = "promo_code", length = 20, updatable = false)
    private String promoCode;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "shipping_name", nullable = false, length = 100, updatable = false)
    private String shippingName;

    @Column(name = "shipping_phone", nullable = false, length = 20, updatable = false)
    private String shippingPhone;

    @Column(name = "shipping_address", nullable = false, length = 300, updatable = false)
    private String shippingAddress;

    @Column(nullable = false, length = 5, updatable = false)
    private String locale;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "cancel_reason", length = 30)
    private String cancelReason;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrderEntity() {
    }

    static OrderEntity from(Order o) {
        var e = new OrderEntity();
        e.id = o.id();
        e.customerId = o.customerId();
        e.subtotalVnd = o.subtotal().vnd();
        e.discountVnd = o.discount().vnd();
        e.totalVnd = o.total().vnd();
        e.promoCode = o.promoCode();
        e.idempotencyKey = o.idempotencyKey();
        e.requestHash = o.requestHash();
        e.shippingName = o.shipping().name();
        e.shippingPhone = o.shipping().phone();
        e.shippingAddress = o.shipping().address();
        e.locale = o.locale();
        e.createdAt = o.createdAt();
        e.applyState(o);
        return e;
    }

    /** Chỉ phần đổi được sau khi tạo: trạng thái, hạn thanh toán, lý do hủy. */
    void applyState(Order o) {
        status = o.status().name();
        expiresAt = o.expiresAt();
        cancelReason = o.cancelReason() == null ? null : o.cancelReason().name();
        updatedAt = o.updatedAt();
    }

    Order toDomain(List<OrderItem> items) {
        return new Order(id, customerId, OrderStatus.valueOf(status), items, Money.of(subtotalVnd),
                Money.of(discountVnd), Money.of(totalVnd), promoCode, idempotencyKey, requestHash,
                new ShippingInfo(shippingName, shippingPhone, shippingAddress), locale, expiresAt,
                cancelReason == null ? null : CancelReason.valueOf(cancelReason), version, createdAt, updatedAt);
    }

    UUID getId() {
        return id;
    }

    long getVersion() {
        return version;
    }
}
