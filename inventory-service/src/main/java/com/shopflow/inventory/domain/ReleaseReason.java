package com.shopflow.inventory.domain;

/**
 * Lý do nhả hàng, lưu ở {@code reservations.release_reason} (Detail Design 5.8, 6.7, 7.2, 7.3).
 * Trùng tên với lý do hủy đơn tương ứng ở order-service.
 */
public enum ReleaseReason {
    /** expireReservationsJob (7.3). */
    RESERVATION_EXPIRED,
    CUSTOMER_CANCELLED,
    ADMIN_CANCELLED,
    /** Cam kết thất bại phía order, order hoàn tiền (8.4). */
    COMMIT_FAILED
}
