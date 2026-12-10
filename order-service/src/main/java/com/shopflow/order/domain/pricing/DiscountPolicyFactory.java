package com.shopflow.order.domain.pricing;

import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.domain.port.Promotions;

/**
 * Factory: mã khuyến mãi → {@link DiscountPolicy} (10.3). Mỗi {@code type} của bảng promotions có
 * một builder; đăng ký thêm builder là cách mở rộng (Open/Closed).
 */
public final class DiscountPolicyFactory {

    private final Promotions promotions;
    private final Map<String, Function<Promotion, DiscountPolicy>> builders;

    public DiscountPolicyFactory(Promotions promotions, Map<String, Function<Promotion, DiscountPolicy>> builders) {
        this.promotions = promotions;
        this.builders = Map.copyOf(builders);
    }

    /** Builder cho PERCENT và BULK (5.4). */
    public static Map<String, Function<Promotion, DiscountPolicy>> defaultBuilders() {
        var map = new HashMap<String, Function<Promotion, DiscountPolicy>>();
        map.put("PERCENT", p -> new PercentageDiscount(p.param("percent")));
        map.put("BULK", p -> new BulkDiscount(p.param("minQty"), p.param("percent")));
        return map;
    }

    /**
     * Không có mã → {@link DiscountPolicy#NONE}. Mã không có, không active, ngoài thời hạn hoặc cấu hình
     * sai → PROMO_INVALID (422).
     */
    public DiscountPolicy fromCode(String code, Instant now) {
        if (code == null || code.isBlank()) {
            return DiscountPolicy.NONE;
        }
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        Promotion promotion = promotions.find(normalized)
                .filter(p -> p.usableAt(now))
                .orElseThrow(() -> invalid(normalized, "not found, inactive or expired"));
        Function<Promotion, DiscountPolicy> builder = builders.get(promotion.type());
        if (builder == null) {
            throw invalid(normalized, "unknown type " + promotion.type());
        }
        try {
            return builder.apply(promotion);
        } catch (IllegalArgumentException e) {
            throw invalid(normalized, e.getMessage());
        }
    }

    private static DomainException invalid(String code, String why) {
        return new DomainException(ErrorCode.PROMO_INVALID, "Promotion " + code + ": " + why);
    }
}
