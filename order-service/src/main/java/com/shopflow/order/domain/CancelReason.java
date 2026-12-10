package com.shopflow.order.domain;

/** Giá trị {@code orders.cancel_reason} (6.7, cuối mục). */
public enum CancelReason {
    OUT_OF_STOCK, RESERVATION_EXPIRED, CUSTOMER_CANCELLED, ADMIN_CANCELLED, COMMIT_FAILED;

    /** Hủy do người dùng: còn hàng đang giữ hoặc đã trừ, phải gửi ReleaseReservation (7.2). */
    public boolean requiresStockRelease() {
        return this == CUSTOMER_CANCELLED || this == ADMIN_CANCELLED;
    }
}
