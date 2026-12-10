package com.shopflow.contracts.inventory;

import java.util.List;
import java.util.UUID;

/**
 * Lệnh order → inventory, topic {@code inventory.commands}, khóa Kafka {@code orderId} (14.2, 14.5).
 * Cùng khóa nên các lệnh của một đơn được xử lý theo đúng thứ tự gửi.
 */
public final class ReservationCommands {

    private ReservationCommands() {
    }

    /** Giữ hàng đủ mọi dòng hoặc không dòng nào (FR-07, BR-04). */
    public record ReserveStock(UUID orderId, List<Line> lines, long ttlSeconds) {
        public static final String TYPE = "ReserveStock";

        public ReserveStock {
            lines = List.copyOf(lines);
        }
    }

    public record Line(UUID variantId, int quantity) {
    }

    /** Thanh toán xong: reservation ACTIVE sang COMMITTED (7.1 pha 4). */
    public record CommitReservation(UUID orderId) {
        public static final String TYPE = "CommitReservation";
    }

    /**
     * Hủy đơn: trả hàng theo trạng thái reservation (7.2).
     *
     * @param reason {@code CUSTOMER_CANCELLED} hoặc {@code ADMIN_CANCELLED}
     */
    public record ReleaseReservation(UUID orderId, String reason) {
        public static final String TYPE = "ReleaseReservation";
    }
}
