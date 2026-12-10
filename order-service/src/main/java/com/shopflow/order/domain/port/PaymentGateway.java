package com.shopflow.order.domain.port;

import java.util.UUID;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.PaymentResult;

/** Cổng thanh toán (giả lập ở dự án này, 4.4). Cài đặt không được log dữ liệu thanh toán. */
public interface PaymentGateway {

    PaymentResult charge(UUID orderId, Money amount);

    /** Hoàn tiền giả lập cho một giao dịch đã APPROVED (8.4). Trả id giao dịch hoàn tiền. */
    String refund(UUID orderId, String transactionId, Money amount);
}
