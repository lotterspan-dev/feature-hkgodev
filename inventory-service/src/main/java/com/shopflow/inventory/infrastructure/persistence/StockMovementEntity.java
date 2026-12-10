package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import com.shopflow.inventory.domain.MovementType;
import com.shopflow.inventory.domain.StockMovement;

/** Bảng {@code stock_movements}, chỉ thêm: {@code @Immutable} nên Hibernate không bao giờ sinh UPDATE. */
@Entity
@Immutable
@Table(name = "stock_movements")
public class StockMovementEntity {

    @Id
    private UUID id;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(nullable = false, length = 10)
    private String type;

    @Column(nullable = false)
    private int quantity;

    @Column(length = 200)
    private String ref;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StockMovementEntity() {
    }

    public static StockMovementEntity from(StockMovement m) {
        var e = new StockMovementEntity();
        e.id = m.id();
        e.variantId = m.variantId();
        e.type = m.type().name();
        e.quantity = m.quantity();
        e.ref = m.ref();
        e.createdAt = m.createdAt();
        return e;
    }

    public StockMovement toDomain() {
        return new StockMovement(id, variantId, MovementType.valueOf(type), quantity, ref, createdAt);
    }
}
