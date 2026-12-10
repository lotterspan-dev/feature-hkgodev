package com.shopflow.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ReservationTest {

    private final UUID a = UUID.fromString("00000000-0000-7000-8000-00000000000a");
    private final UUID b = UUID.fromString("00000000-0000-7000-8000-00000000000b");
    private final UUID high = UUID.fromString("f0000000-0000-7000-8000-000000000001");
    private final Instant now = Instant.parse("2026-12-08T00:00:00Z");

    @Test
    void linesAreSortedByVariantIdText() {
        var sorted = Reservation.sortedDistinct(List.of(
                new ReservationLine(high, 1), new ReservationLine(b, 1), new ReservationLine(a, 1)));

        assertThat(sorted).extracting(ReservationLine::variantId).containsExactly(a, b, high);
    }

    /** UUID.compareTo so sánh có dấu: "f0..." đứng trước "00..."; thứ tự khóa phải theo dạng chữ. */
    @Test
    void lockOrderIsNotJavaSignedUuidOrder() {
        assertThat(high.compareTo(a)).isNegative();
        assertThat(Reservation.LOCK_ORDER.compare(new ReservationLine(high, 1), new ReservationLine(a, 1))).isPositive();
    }

    @Test
    void rejectsEmptyAndDuplicateLines() {
        assertThatIllegalArgumentException().isThrownBy(() -> Reservation.sortedDistinct(List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> Reservation.sortedDistinct(List.of(
                new ReservationLine(a, 1), new ReservationLine(a, 2))));
        assertThatIllegalArgumentException().isThrownBy(() -> new ReservationLine(a, 0));
    }

    @Test
    void releaseReasonOnlyWhenReleased() {
        var lines = List.of(new ReservationLine(a, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> new Reservation(a, b, ReservationStatus.ACTIVE,
                ReleaseReason.CUSTOMER_CANCELLED, now, now, lines));
        assertThatIllegalArgumentException().isThrownBy(() -> new Reservation(a, b, ReservationStatus.RELEASED,
                null, now, now, lines));
        assertThat(new Reservation(a, b, ReservationStatus.RELEASED, ReleaseReason.RESERVATION_EXPIRED, now, now,
                lines).releaseReason()).isEqualTo(ReleaseReason.RESERVATION_EXPIRED);
    }

    @Test
    void movementQuantityMustBePositiveExceptAdjust() {
        assertThatIllegalArgumentException().isThrownBy(
                () -> new StockMovement(a, b, MovementType.RESERVE, 0, null, now));
        assertThat(new StockMovement(a, b, MovementType.ADJUST, -3, "count", now).quantity()).isEqualTo(-3);
    }
}
