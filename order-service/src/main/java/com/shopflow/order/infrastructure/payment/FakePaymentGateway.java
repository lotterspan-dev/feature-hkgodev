package com.shopflow.order.infrastructure.payment;

import java.util.UUID;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.PaymentResult;
import com.shopflow.order.domain.port.PaymentGateway;

/**
 * Cổng giả lập (14.3): số tiền vượt {@code payment.fake.limit-vnd} (mặc định 30.000.000) bị từ chối,
 * còn lại được chấp nhận. Mã giao dịch là UUID ngẫu nhiên, duy nhất (uk_payments_transaction).
 */
public class FakePaymentGateway implements PaymentGateway {

    private final Money limit;

    public FakePaymentGateway(Money limit) {
        this.limit = limit;
    }

    @Override
    public PaymentResult charge(UUID orderId, Money amount) {
        String transactionId = "fake-" + UUID.randomUUID();
        if (amount.compareTo(limit) > 0) {
            return new PaymentResult.Declined(transactionId, "LIMIT_EXCEEDED");
        }
        return new PaymentResult.Approved(transactionId);
    }

    @Override
    public String refund(UUID orderId, String transactionId, Money amount) {
        return "fake-refund-" + UUID.randomUUID();
    }
}
