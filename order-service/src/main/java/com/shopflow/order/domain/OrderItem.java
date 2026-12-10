package com.shopflow.order.domain;

import java.util.Objects;
import java.util.UUID;

/** Dòng đơn đã chụp sku, tên (theo orders.locale) và giá lúc tạo đơn (BR-02, BR-21). */
public record OrderItem(UUID variantId, String sku, String productName, int quantity, Money unitPrice) {

    public OrderItem {
        Objects.requireNonNull(variantId, "variantId");
        Objects.requireNonNull(sku, "sku");
        Objects.requireNonNull(productName, "productName");
        Objects.requireNonNull(unitPrice, "unitPrice");
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity must be positive");
        }
    }

    public Money lineTotal() {
        return unitPrice.times(quantity);
    }
}
