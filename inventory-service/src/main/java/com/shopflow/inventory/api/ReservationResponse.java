package com.shopflow.inventory.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.shopflow.inventory.domain.Reservation;

/** Trạng thái giữ hàng để điều tra (6.3). */
public record ReservationResponse(UUID reservationId, UUID orderId, String status, String releaseReason,
        Instant expiresAt, Instant createdAt, List<Line> lines) {

    public record Line(UUID variantId, int quantity) {
    }

    static ReservationResponse from(Reservation r) {
        return new ReservationResponse(r.id(), r.orderId(), r.status().name(),
                r.releaseReason() == null ? null : r.releaseReason().name(), r.expiresAt(), r.createdAt(),
                r.lines().stream().map(l -> new Line(l.variantId(), l.quantity())).toList());
    }
}
