package com.shopflow.order.application;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.pricing.BestOfDiscount;
import com.shopflow.order.domain.pricing.DiscountPolicy;
import com.shopflow.order.domain.pricing.DiscountPolicyFactory;

/**
 * Tính mức giảm cho đơn (FR-12, BR-03). Chỉ biết interface {@link DiscountPolicy}: loại khuyến mãi mới
 * không đụng tới class này.
 */
@Service
public class PricingService {

    private final DiscountPolicyFactory policies;

    public PricingService(DiscountPolicyFactory policies) {
        this.policies = policies;
    }

    /** Mức giảm có lợi nhất cho khách, không vượt subtotal; mã sai ném PROMO_INVALID. */
    public Money discount(List<OrderItem> items, String promoCode, Instant now) {
        DiscountPolicy fromCode = policies.fromCode(promoCode, now);
        return new BestOfDiscount(List.of(DiscountPolicy.NONE, fromCode)).discount(items);
    }
}
