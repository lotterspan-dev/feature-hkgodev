package com.shopflow.inventory.domain;

/** Trạng thái giữ hàng (Detail Design 5.3, 7.1–7.3). Chỉ đi ACTIVE → COMMITTED → RELEASED hoặc ACTIVE → RELEASED. */
public enum ReservationStatus {
    ACTIVE,
    COMMITTED,
    RELEASED
}
