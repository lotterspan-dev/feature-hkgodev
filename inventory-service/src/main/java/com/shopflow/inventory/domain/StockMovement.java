package com.shopflow.inventory.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** Một dòng sổ kho, chỉ thêm (Detail Design 5.3). Xem {@link MovementType} về dấu của quantity. */
public record StockMovement(UUID id, UUID variantId, MovementType type, int quantity, @Nullable String ref,
        Instant createdAt) {

    public static final int REF_MAX_LENGTH = 200;

    public StockMovement {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(variantId, "variantId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(createdAt, "createdAt");
        if (type != MovementType.ADJUST && quantity <= 0) {
            throw new IllegalArgumentException(type + " quantity must be > 0: " + quantity);
        }
        if (ref != null && ref.length() > REF_MAX_LENGTH) {
            throw new IllegalArgumentException("ref longer than " + REF_MAX_LENGTH);
        }
    }
}
