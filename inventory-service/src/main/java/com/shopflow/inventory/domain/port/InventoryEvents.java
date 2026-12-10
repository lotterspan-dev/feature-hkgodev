package com.shopflow.inventory.domain.port;

import java.util.List;
import java.util.UUID;

import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.Shortage;

import com.shopflow.inventory.domain.InventoryItem;

/**
 * Sự kiện ra ngoài, ghi vào outbox trong cùng transaction với thay đổi nghiệp vụ (Detail Design 8.2).
 * Không gửi Kafka trực tiếp: OutboxPublisher (T07.1) gửi sau khi transaction commit.
 */
public interface InventoryEvents {

    /** StockLevelChanged với trạng thái và version sau thay đổi (7.4). */
    void stockLevelChanged(InventoryItem item);

    /** Kết quả xử lý lệnh, khóa Kafka orderId (14.5). */
    void stockReserved(Reservation reservation);

    void stockReservationFailed(UUID orderId, List<Shortage> shortages);

    void reservationCommitted(UUID orderId);

    /** @param cause {@code RESERVATION_RELEASED} hoặc {@code RESERVATION_NOT_FOUND} */
    void reservationCommitFailed(UUID orderId, String cause);

    void reservationReleased(UUID orderId, ReleaseReason reason);
}
