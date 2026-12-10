package com.shopflow.order.domain.port;

import java.util.List;
import java.util.UUID;

import com.shopflow.order.domain.Payment;

/** Bảng payments. UNIQUE trên cột sinh bảo đảm tối đa một APPROVED mỗi đơn (8.3). */
public interface Payments {

    void insert(Payment payment);

    List<Payment> findByOrder(UUID orderId);
}
