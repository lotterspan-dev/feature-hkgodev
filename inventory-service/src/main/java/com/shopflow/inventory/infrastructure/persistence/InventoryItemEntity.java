package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.shopflow.inventory.domain.InventoryItem;

/**
 * Bảng {@code inventory_items}. Chỉ đường lạnh (điều chỉnh tồn) sửa qua entity này để dùng {@code @Version}
 * (8.1); đường nóng sửa bằng UPDATE có điều kiện ({@link JdbcInventoryItems}) và cũng tăng {@code version}.
 */
@Entity
@Table(name = "inventory_items")
public class InventoryItemEntity {

    @Id
    @Column(name = "variant_id")
    private UUID variantId;

    @Column(nullable = false, length = 40)
    private String sku;

    @Column(name = "on_hand", nullable = false)
    private int onHand;

    @Column(nullable = false)
    private int reserved;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryItemEntity() {
    }

    public InventoryItemEntity(UUID variantId, String sku, int onHand, Instant now) {
        this.variantId = variantId;
        this.sku = sku;
        this.onHand = onHand;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public InventoryItem toDomain() {
        return new InventoryItem(variantId, sku, onHand, reserved, version);
    }

    public void changeOnHand(int newOnHand, Instant now) {
        this.onHand = newOnHand;
        this.updatedAt = now;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public int getOnHand() {
        return onHand;
    }

    public int getReserved() {
        return reserved;
    }

    public long getVersion() {
        return version;
    }
}
