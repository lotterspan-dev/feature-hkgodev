package com.shopflow.order.domain.pricing;

import java.util.List;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;

/** BULK: giảm p% cho các dòng có số lượng từ {@code minQty} trở lên (BR-03). */
public record BulkDiscount(int minQty, int percent) implements DiscountPolicy {

    public BulkDiscount {
        if (minQty < 1) {
            throw new IllegalArgumentException("minQty must be positive: " + minQty);
        }
        if (percent < 1 || percent > 50) {
            throw new IllegalArgumentException("percent must be 1..50: " + percent);
        }
    }

    @Override
    public Money discount(List<OrderItem> items) {
        return items.stream()
                .filter(i -> i.quantity() >= minQty)
                .map(OrderItem::lineTotal)
                .reduce(Money.ZERO, Money::plus)
                .percent(percent);
    }
}
