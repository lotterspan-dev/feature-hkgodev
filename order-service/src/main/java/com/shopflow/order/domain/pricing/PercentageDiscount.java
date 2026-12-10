package com.shopflow.order.domain.pricing;

import java.util.List;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;

/** PERCENT: giảm p% trên subtotal, p từ 1 đến 50 (BR-03). */
public record PercentageDiscount(int percent) implements DiscountPolicy {

    public PercentageDiscount {
        if (percent < 1 || percent > 50) {
            throw new IllegalArgumentException("percent must be 1..50: " + percent);
        }
    }

    @Override
    public Money discount(List<OrderItem> items) {
        return DiscountPolicy.subtotal(items).percent(percent);
    }
}
