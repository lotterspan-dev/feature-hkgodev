package com.shopflow.order.domain.pricing;

import java.util.List;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;

/** Chọn mức giảm có lợi nhất cho khách trong các policy, không vượt subtotal (BR-03). */
public record BestOfDiscount(List<DiscountPolicy> policies) implements DiscountPolicy {

    public BestOfDiscount {
        policies = List.copyOf(policies);
    }

    @Override
    public Money discount(List<OrderItem> items) {
        Money best = policies.stream().map(p -> p.discount(items)).max(Money::compareTo).orElse(Money.ZERO);
        return best.min(DiscountPolicy.subtotal(items));
    }
}
