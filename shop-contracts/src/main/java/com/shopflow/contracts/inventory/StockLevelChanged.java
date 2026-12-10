package com.shopflow.contracts.inventory;

import java.util.UUID;

/**
 * Tồn kho một biến thể vừa đổi (Detail Design 7.4, 14.5). Topic {@code inventory.events}, khóa Kafka
 * {@code variantId} (C8) để mọi thay đổi của một biến thể đi theo thứ tự.
 *
 * <p>{@code version} là {@code inventory_items.version} sau thay đổi: catalog chỉ áp dụng khi lớn hơn
 * phiên bản đang lưu (8.3), nên sự kiện đến muộn hay gửi trùng không ghi đè số mới hơn.
 */
public record StockLevelChanged(UUID variantId, int onHand, int reserved, int available, long version) {

    public static final String TYPE = "StockLevelChanged";
}
