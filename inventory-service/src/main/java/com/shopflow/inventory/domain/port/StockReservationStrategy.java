package com.shopflow.inventory.domain.port;

import java.time.Instant;
import java.util.UUID;

/**
 * Cách giữ {@code quantity} đơn vị của một biến thể trong transaction hiện tại (Detail Design 8.1, T04.4):
 * tăng reserved nếu available đủ, và tăng version. Trả false khi không đủ hàng hoặc không có dòng tồn kho;
 * khi đó transaction của reservation phải rollback.
 *
 * <p>Cài đặt: UPDATE có điều kiện (ADR 0004).
 */
public interface StockReservationStrategy {

    boolean tryReserve(UUID variantId, int quantity, Instant now);
}
