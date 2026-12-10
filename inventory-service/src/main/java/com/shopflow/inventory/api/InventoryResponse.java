package com.shopflow.inventory.api;

import java.util.UUID;

import com.shopflow.inventory.domain.InventoryItem;

/** {onHand, reserved, available, version} (6.3), thêm variantId và sku để dễ đọc. */
public record InventoryResponse(UUID variantId, String sku, int onHand, int reserved, int available, long version) {

    static InventoryResponse from(InventoryItem item) {
        return new InventoryResponse(item.variantId(), item.sku(), item.onHand(), item.reserved(), item.available(),
                item.version());
    }
}
