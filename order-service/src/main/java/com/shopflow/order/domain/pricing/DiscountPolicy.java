package com.shopflow.order.domain.pricing;

import java.util.List;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;

/**
 * Strategy tính mức giảm (FR-12, BR-03, 10.3). Thêm loại khuyến mãi mới = thêm một cài đặt và đăng ký
 * nó ở {@link DiscountPolicyFactory}, không sửa PricingService (Open/Closed).
 */
@FunctionalInterface
public interface DiscountPolicy {

    DiscountPolicy NONE = items -> Money.ZERO;

    Money discount(List<OrderItem> items);

    static Money subtotal(List<OrderItem> items) {
        return items.stream().map(OrderItem::lineTotal).reduce(Money.ZERO, Money::plus);
    }
}
