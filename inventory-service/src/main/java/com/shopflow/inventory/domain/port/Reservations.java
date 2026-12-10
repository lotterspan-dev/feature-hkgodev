package com.shopflow.inventory.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.ReservationStatus;

public interface Reservations {

    /** Đọc kèm các dòng trong một câu truy vấn (không N+1). */
    Optional<Reservation> findByOrderId(UUID orderId);

    /**
     * Đọc và khóa dòng reservation ({@code SELECT ... FOR UPDATE}) cho tới hết transaction: commit, release
     * và job hết hạn trên cùng đơn chạy nối tiếp, bên sau thấy trạng thái bên trước đã ghi.
     */
    Optional<Reservation> lockByOrderId(UUID orderId);

    /**
     * Ghi reservation mới kèm các dòng và ghi xuống DB ngay. Đơn đã có reservation (UNIQUE order_id)
     * thì ném {@link DuplicateReservationException}.
     */
    void insert(Reservation reservation);

    /** Đổi trạng thái của reservation đã khóa bằng {@link #lockByOrderId}. */
    void updateStatus(UUID reservationId, ReservationStatus status, ReleaseReason releaseReason, Instant now);

    final class DuplicateReservationException extends RuntimeException {
        public DuplicateReservationException(UUID orderId, Throwable cause) {
            super("Reservation already exists for order " + orderId, cause);
        }
    }
}
