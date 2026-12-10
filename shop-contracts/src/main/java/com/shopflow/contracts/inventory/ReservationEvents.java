package com.shopflow.contracts.inventory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Sự kiện inventory → order về reservation, topic {@code inventory.events}, khóa Kafka {@code orderId}
 * (14.2, 14.5). {@link StockLevelChanged} cùng topic nhưng khóa variantId.
 */
public final class ReservationEvents {

    private ReservationEvents() {
    }

    public record StockReserved(UUID orderId, UUID reservationId, Instant expiresAt) {
        public static final String TYPE = "StockReserved";
    }

    public record StockReservationFailed(UUID orderId, List<Shortage> shortages) {
        public static final String TYPE = "StockReservationFailed";

        public StockReservationFailed {
            shortages = List.copyOf(shortages);
        }
    }

    public record Shortage(UUID variantId, int requested, int available) {
    }

    public record ReservationCommitted(UUID orderId) {
        public static final String TYPE = "ReservationCommitted";
    }

    /** @param cause ví dụ {@code RESERVATION_RELEASED}, {@code RESERVATION_NOT_FOUND} */
    public record ReservationCommitFailed(UUID orderId, String cause) {
        public static final String TYPE = "ReservationCommitFailed";
    }

    /** @param reason giá trị {@code release_reason}, ví dụ {@code RESERVATION_EXPIRED} */
    public record ReservationReleased(UUID orderId, String reason) {
        public static final String TYPE = "ReservationReleased";
    }
}
