package com.shopflow.inventory.domain;

import java.util.Objects;
import java.util.UUID;

public record ReservationLine(UUID variantId, int quantity) {

    public ReservationLine {
        Objects.requireNonNull(variantId, "variantId");
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be > 0: " + quantity);
        }
    }
}
