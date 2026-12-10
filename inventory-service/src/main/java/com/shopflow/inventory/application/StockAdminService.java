package com.shopflow.inventory.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.domain.InventoryItem;
import com.shopflow.inventory.domain.MovementType;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.StockMovement;
import com.shopflow.inventory.domain.port.InventoryEvents;
import com.shopflow.inventory.domain.port.InventoryItems;
import com.shopflow.inventory.domain.port.Reservations;
import com.shopflow.inventory.domain.port.StockMovements;

/**
 * Nhập kho và điều chỉnh tồn của ADMIN (FR-05, Detail Design 6.3). Mỗi thay đổi ghi một dòng
 * stock_movements và một dòng outbox StockLevelChanged trong cùng transaction.
 */
@Service
public class StockAdminService {

    private final InventoryItems items;
    private final Reservations reservations;
    private final StockMovements movements;
    private final InventoryEvents events;
    private final Clock clock;

    public StockAdminService(InventoryItems items, Reservations reservations, StockMovements movements,
            InventoryEvents events, Clock clock) {
        this.items = items;
        this.reservations = reservations;
        this.movements = movements;
        this.events = events;
        this.clock = clock;
    }

    /** Nhập kho: cộng on_hand, tạo dòng tồn nếu biến thể chưa có. Nguyên tử ở DB nên không xung đột phiên bản. */
    @Transactional
    @Audited(action = "STOCK_RECEIVE", resourceType = "INVENTORY_ITEM")
    public InventoryItem receive(UUID variantId, String sku, int quantity) {
        Instant now = clock.instant();
        InventoryItem item = items.receive(variantId, sku, quantity, now);
        movements.append(new StockMovement(UuidV7.generate(clock), variantId, MovementType.RECEIPT, quantity, "receipt", now));
        events.stockLevelChanged(item);
        return item;
    }

    /**
     * Đặt on_hand về {@code newOnHand} (đường lạnh, 8.1). {@code expectedVersion} là version client đã đọc
     * từ GET: khác thì 409 VERSION_CONFLICT, client tải lại. {@code newOnHand < reserved} thì 400.
     */
    @Transactional
    @Audited(action = "STOCK_ADJUST", resourceType = "INVENTORY_ITEM")
    public InventoryItem adjust(UUID variantId, int newOnHand, String reason, long expectedVersion) {
        InventoryItem before = get(variantId);
        if (before.version() != expectedVersion) {
            throw new DomainException(ErrorCode.VERSION_CONFLICT,
                    "Adjust " + variantId + " expected version " + expectedVersion + " but is " + before.version());
        }
        before.checkAdjustment(newOnHand);
        Instant now = clock.instant();
        InventoryItem after = items.adjust(variantId, expectedVersion, newOnHand, now);
        movements.append(new StockMovement(UuidV7.generate(clock), variantId, MovementType.ADJUST,
                newOnHand - before.onHand(), reason, now));
        events.stockLevelChanged(after);
        return after;
    }

    @Transactional(readOnly = true)
    public InventoryItem get(UUID variantId) {
        return items.find(variantId).orElseThrow(
                () -> new DomainException(ErrorCode.NOT_FOUND, "No inventory item " + variantId));
    }

    @Transactional(readOnly = true)
    public Reservation reservation(UUID orderId) {
        return reservations.findByOrderId(orderId).orElseThrow(
                () -> new DomainException(ErrorCode.NOT_FOUND, "No reservation for order " + orderId));
    }
}
