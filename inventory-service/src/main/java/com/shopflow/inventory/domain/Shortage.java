package com.shopflow.inventory.domain;

import java.util.UUID;

/** Một dòng không đủ hàng; payload {@code StockReservationFailed.shortages} (Detail Design 14.5). */
public record Shortage(UUID variantId, int requested, int available) {
}
