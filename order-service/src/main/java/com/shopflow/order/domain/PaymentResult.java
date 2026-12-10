package com.shopflow.order.domain;

/** Kết quả cổng thanh toán. Sealed: switch không cần nhánh default (T05.2). */
public sealed interface PaymentResult {

    record Approved(String transactionId) implements PaymentResult {
    }

    /** @param reason mã lý do ngắn cho log, không chứa dữ liệu thanh toán */
    record Declined(String transactionId, String reason) implements PaymentResult {
    }
}
