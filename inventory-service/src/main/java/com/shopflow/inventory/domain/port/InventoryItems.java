package com.shopflow.inventory.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.shopflow.inventory.domain.InventoryItem;

/**
 * Kho dòng tồn kho. Mọi thay đổi số lượng là một câu UPDATE nguyên tử ở DB và tăng {@code version}
 * (để StockLevelChanged có thứ tự, và để điều chỉnh tay trên phiên bản cũ bị phát hiện).
 * Các hàm đọc luôn đọc từ DB, không trả bản cũ trong cache của phiên.
 */
public interface InventoryItems {

    Optional<InventoryItem> find(UUID variantId);

    List<InventoryItem> findAll(Collection<UUID> variantIds);

    /** Nhập kho: tạo dòng nếu chưa có (on_hand = quantity), có rồi thì cộng on_hand. Trả trạng thái mới. */
    InventoryItem receive(UUID variantId, String sku, int quantity, Instant now);

    /**
     * Điều chỉnh on_hand bằng optimistic locking (8.1 đường lạnh): {@code expectedVersion} khác phiên bản
     * hiện tại, hoặc có người sửa xen giữa, thì ném DomainException VERSION_CONFLICT.
     */
    InventoryItem adjust(UUID variantId, long expectedVersion, int newOnHand, Instant now);

    /** Cam kết: on_hand -= quantity, reserved -= quantity. Trả false nếu reserved không đủ (không được xảy ra). */
    boolean commit(UUID variantId, int quantity, Instant now);

    /** Nhả hàng đang giữ: reserved -= quantity. */
    boolean releaseReserved(UUID variantId, int quantity, Instant now);

    /** Trả hàng đã bán về kho khi hủy đơn đã cam kết: on_hand += quantity. */
    boolean restoreOnHand(UUID variantId, int quantity, Instant now);
}
