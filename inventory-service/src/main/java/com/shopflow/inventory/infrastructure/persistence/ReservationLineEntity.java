package com.shopflow.inventory.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/** Bảng {@code reservation_lines}, khóa chính (reservation_id, variant_id). */
@Entity
@Table(name = "reservation_lines")
public class ReservationLineEntity {

    @EmbeddedId
    private Id id;

    @MapsId("reservationId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id")
    private ReservationEntity reservation;

    @Column(nullable = false)
    private int quantity;

    protected ReservationLineEntity() {
    }

    ReservationLineEntity(ReservationEntity reservation, UUID variantId, int quantity) {
        this.id = new Id(null, variantId);
        this.reservation = reservation;
        this.quantity = quantity;
    }

    public UUID variantId() {
        return id.variantId;
    }

    public int getQuantity() {
        return quantity;
    }

    @Embeddable
    public static class Id implements Serializable {

        @Column(name = "reservation_id")
        private UUID reservationId;

        @Column(name = "variant_id")
        private UUID variantId;

        protected Id() {
        }

        Id(UUID reservationId, UUID variantId) {
            this.reservationId = reservationId;
            this.variantId = variantId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Id other && Objects.equals(reservationId, other.reservationId)
                    && Objects.equals(variantId, other.variantId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(reservationId, variantId);
        }
    }
}
