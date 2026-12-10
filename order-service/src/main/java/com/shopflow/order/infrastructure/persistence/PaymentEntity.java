package com.shopflow.order.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.Payment;

/** Bảng payments (chỉ thêm). Cột sinh approved_order_id do DB tính, entity không map. */
@Entity
@Immutable
@Table(name = "payments")
public class PaymentEntity {
    @Id
    private UUID id;
    @Column(name = "order_id", nullable = false)
    private UUID orderId;
    @Column(nullable = false, length = 10)
    private String status;
    @Column(name = "transaction_id", nullable = false, length = 64)
    private String transactionId;
    @Column(name = "amount_vnd", nullable = false)
    private long amountVnd;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PaymentEntity() {
    }

    PaymentEntity(Payment p) {
        id = p.id();
        orderId = p.orderId();
        status = p.status().name();
        transactionId = p.transactionId();
        amountVnd = p.amount().vnd();
        createdAt = p.createdAt();
    }

    Payment toDomain() {
        return new Payment(id, orderId, Payment.Status.valueOf(status), transactionId, Money.of(amountVnd), createdAt);
    }
}
