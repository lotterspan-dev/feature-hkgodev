package com.shopflow.order.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Một dòng payments, chỉ thêm (5.4). Hoàn tiền là một dòng REFUNDED mới, dòng APPROVED giữ nguyên. */
public record Payment(UUID id, UUID orderId, Status status, String transactionId, Money amount, Instant createdAt) {

    public enum Status { APPROVED, DECLINED, REFUNDED }

    public Payment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(amount, "amount");
    }
}
