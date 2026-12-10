package com.shopflow.inventory.domain;

/** Kết quả nhả hàng theo trạng thái hiện tại (Detail Design 7.2, C5). */
public sealed interface ReleaseResult {

    /**
     * Đã chuyển sang RELEASED. {@code previous} = ACTIVE: reserved giảm; = COMMITTED: on_hand được cộng lại
     * (movement ADJUST), reserved giữ nguyên.
     */
    record Released(Reservation reservation, ReservationStatus previous) implements ReleaseResult {
    }

    /** Đã RELEASED từ trước: bỏ qua, gửi trùng không cộng hai lần. */
    record AlreadyReleased(Reservation reservation) implements ReleaseResult {
    }

    /**
     * Hết hạn (RESERVATION_EXPIRED) gặp reservation đã COMMITTED: thanh toán đã thắng cuộc đua, hàng đã
     * bán, không được trả về kho (7.3: hết hạn chỉ đụng reservation ACTIVE). Không đổi gì.
     */
    record NotExpirable(Reservation reservation) implements ReleaseResult {
    }

    record NotFound() implements ReleaseResult {
    }
}
