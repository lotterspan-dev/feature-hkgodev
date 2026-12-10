package com.shopflow.order.domain.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.application.PricingService;
import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.port.Promotions;

/** T06.1: FR-12, BR-03 và Open/Closed của PricingService. */
class DiscountTest {

    private static final Instant NOW = Instant.parse("2026-12-08T03:00:00Z");
    private static final Instant JAN = Instant.parse("2026-01-01T00:00:00Z");

    private final Map<String, Promotion> table = Map.of(
            "BULK5", new Promotion("BULK5", "BULK", Map.of("minQty", 10, "percent", 5), true, JAN, null),
            "SALE50", new Promotion("SALE50", "PERCENT", Map.of("percent", 50), true, JAN, null),
            "OLD", new Promotion("OLD", "PERCENT", Map.of("percent", 20), true, JAN, Instant.parse("2026-06-01T00:00:00Z")),
            "OFF", new Promotion("OFF", "PERCENT", Map.of("percent", 10), false, JAN, null),
            "FLAT", new Promotion("FLAT", "FIXED", Map.of("amount", 70_000), true, JAN, null));
    private final Promotions promotions = code -> Optional.ofNullable(table.get(code));

    private final List<OrderItem> fr12Items = List.of(item(10, 100_000), item(2, 100_000));

    @Test
    void fr12Bulk5DiscountsOnlyQualifyingLine() {
        var pricing = new PricingService(new DiscountPolicyFactory(promotions, DiscountPolicyFactory.defaultBuilders()));
        assertThat(pricing.discount(fr12Items, "bulk5", NOW)).isEqualTo(Money.of(50_000));
        assertThat(pricing.discount(fr12Items, null, NOW)).isEqualTo(Money.ZERO);
    }

    @Test
    void discountNeverExceedsSubtotal() {
        DiscountPolicy huge = items -> Money.of(10_000_000);
        assertThat(new BestOfDiscount(List.of(DiscountPolicy.NONE, huge)).discount(fr12Items))
                .isEqualTo(Money.of(1_200_000));
    }

    @Test
    void unknownExpiredOrInactiveCodeIsPromoInvalid() {
        var factory = new DiscountPolicyFactory(promotions, DiscountPolicyFactory.defaultBuilders());
        for (String code : List.of("NOPE", "OLD", "OFF", "FLAT")) {
            assertThatThrownBy(() -> factory.fromCode(code, NOW)).isInstanceOf(DomainException.class)
                    .extracting(e -> ((DomainException) e).code()).isEqualTo(ErrorCode.PROMO_INVALID);
        }
    }

    /** Open/Closed: thêm loại FIXED chỉ bằng cách đăng ký builder, PricingService giữ nguyên. */
    @Test
    void newPolicyTypeWithoutTouchingPricingService() {
        var builders = DiscountPolicyFactory.defaultBuilders();
        builders.put("FIXED", p -> items -> Money.of(p.param("amount")));
        var pricing = new PricingService(new DiscountPolicyFactory(promotions, builders));
        assertThat(pricing.discount(fr12Items, "FLAT", NOW)).isEqualTo(Money.of(70_000));
    }

    private static OrderItem item(int quantity, long price) {
        return new OrderItem(UUID.randomUUID(), "SKU-" + quantity, "P", quantity, Money.of(price));
    }
}
