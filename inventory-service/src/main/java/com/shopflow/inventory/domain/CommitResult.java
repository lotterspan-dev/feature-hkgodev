package com.shopflow.inventory.domain;

/** Kết quả cam kết hàng sau thanh toán (Detail Design 7.1 pha 4, 8.4). */
public sealed interface CommitResult {

    /** ACTIVE → COMMITTED, on_hand và reserved cùng giảm → ReservationCommitted. */
    record Committed(Reservation reservation) implements CommitResult {
    }

    /** Đã COMMITTED từ trước (lệnh gửi lại): không trừ thêm → vẫn ReservationCommitted. */
    record AlreadyCommitted(Reservation reservation) implements CommitResult {
    }

    /** Đã RELEASED (hết hạn hoặc bị hủy trước): không cam kết được → ReservationCommitFailed, order hoàn tiền. */
    record AlreadyReleased(Reservation reservation) implements CommitResult {
    }

    /** Không có reservation cho đơn này → ReservationCommitFailed. */
    record NotFound() implements CommitResult {
    }
}
