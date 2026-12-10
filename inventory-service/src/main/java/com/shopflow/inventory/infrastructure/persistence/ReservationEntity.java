package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReservationStatus;

/** Bảng {@code reservations}; các dòng lưu cùng lần persist nhờ cascade. */
@Entity
@Table(name = "reservations")
public class ReservationEntity {

    @Id
    private UUID id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, length = 12)
    private String status;

    @Column(name = "release_reason", length = 30)
    private String releaseReason;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "reservation", cascade = CascadeType.PERSIST)
    private List<ReservationLineEntity> lines = new ArrayList<>();

    protected ReservationEntity() {
    }

    public static ReservationEntity from(Reservation r) {
        var e = new ReservationEntity();
        e.id = r.id();
        e.orderId = r.orderId();
        e.status = r.status().name();
        e.releaseReason = r.releaseReason() == null ? null : r.releaseReason().name();
        e.expiresAt = r.expiresAt();
        e.createdAt = r.createdAt();
        e.updatedAt = r.createdAt();
        for (ReservationLine line : r.lines()) {
            e.lines.add(new ReservationLineEntity(e, line.variantId(), line.quantity()));
        }
        return e;
    }

    public Reservation toDomain() {
        return new Reservation(id, orderId, ReservationStatus.valueOf(status),
                releaseReason == null ? null : ReleaseReason.valueOf(releaseReason), expiresAt, createdAt,
                lines.stream().map(l -> new ReservationLine(l.variantId(), l.getQuantity())).toList());
    }

    public void changeStatus(ReservationStatus newStatus, ReleaseReason reason, Instant now) {
        this.status = newStatus.name();
        this.releaseReason = reason == null ? null : reason.name();
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public List<ReservationLineEntity> getLines() {
        return lines;
    }
}
