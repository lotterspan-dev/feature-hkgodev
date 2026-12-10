package com.shopflow.order.domain.pricing;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Một dòng promotions (5.4). {@code params} theo {@code type}: PERCENT có {@code percent};
 * BULK có {@code minQty}, {@code percent}.
 */
public record Promotion(String code, String type, Map<String, Integer> params, boolean active, Instant validFrom,
        Instant validTo) {

    public Promotion {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(validFrom, "validFrom");
        params = Map.copyOf(params);
    }

    /** Active và {@code validFrom <= now < validTo} (validTo null là không hết hạn). */
    public boolean usableAt(Instant now) {
        return active && !now.isBefore(validFrom) && (validTo == null || now.isBefore(validTo));
    }

    /** @throws IllegalArgumentException khi thiếu tham số */
    public int param(String name) {
        Integer value = params.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Promotion " + code + " misses param " + name);
        }
        return value;
    }
}
