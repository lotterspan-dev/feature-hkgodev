package com.shopflow.order.infrastructure.payment;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.PaymentResult;
import com.shopflow.order.domain.port.PaymentGateway;

/**
 * Decorator ghi log mỗi lần gọi cổng (T06.2). Chỉ ghi orderId, kết quả và thời gian; không ghi số tiền,
 * mã giao dịch hay dữ liệu thanh toán nào khác (CLAUDE.md, BR-22).
 */
public class LoggingPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(LoggingPaymentGateway.class);

    private final PaymentGateway delegate;

    public LoggingPaymentGateway(PaymentGateway delegate) {
        this.delegate = delegate;
    }

    @Override
    public PaymentResult charge(UUID orderId, Money amount) {
        long start = System.nanoTime();
        PaymentResult result = delegate.charge(orderId, amount);
        String outcome = switch (result) {
            case PaymentResult.Approved a -> "APPROVED";
            case PaymentResult.Declined d -> "DECLINED " + d.reason();
        };
        log.info("Payment charge order={} result={} tookMs={}", orderId, outcome, (System.nanoTime() - start) / 1_000_000);
        return result;
    }

    @Override
    public String refund(UUID orderId, String transactionId, Money amount) {
        String refundId = delegate.refund(orderId, transactionId, amount);
        log.info("Payment refund order={}", orderId);
        return refundId;
    }
}
