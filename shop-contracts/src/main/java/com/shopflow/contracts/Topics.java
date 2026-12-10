package com.shopflow.contracts;

/**
 * Tên topic Kafka (Detail Design 14.2). Topic do container {@code kafka-init} trong
 * người cài Kafka tạo (deploy/README.md); broker tắt tự tạo topic.
 */
public final class Topics {

    /** order → inventory: ReserveStock, CommitReservation, ReleaseReservation. Khóa: orderId. */
    public static final String INVENTORY_COMMANDS = "inventory.commands";

    /**
     * inventory → order, catalog: StockReserved, StockReservationFailed, ReservationCommitted,
     * ReservationCommitFailed, ReservationReleased (khóa orderId), StockLevelChanged (khóa variantId).
     */
    public static final String INVENTORY_EVENTS = "inventory.events";

    /** order → báo cáo, thông báo (tùy chọn): OrderPaid, OrderCancelled, OrderShipped. Khóa: orderId. */
    public static final String ORDER_EVENTS = "order.events";

    /** Hậu tố topic dead letter: message lỗi sau 3 lần thử (8.5). */
    public static final String DLT_SUFFIX = ".DLT";

    public static final String INVENTORY_COMMANDS_DLT = INVENTORY_COMMANDS + DLT_SUFFIX;
    public static final String INVENTORY_EVENTS_DLT = INVENTORY_EVENTS + DLT_SUFFIX;
    public static final String ORDER_EVENTS_DLT = ORDER_EVENTS + DLT_SUFFIX;

    /**
     * Topic của từng loại message: publisher outbox suy topic từ cột {@code type} (C8). Thêm loại
     * message mới thì thêm vào đây.
     */
    private static final java.util.Map<String, String> BY_TYPE = java.util.Map.ofEntries(
            java.util.Map.entry("ReserveStock", INVENTORY_COMMANDS),
            java.util.Map.entry("CommitReservation", INVENTORY_COMMANDS),
            java.util.Map.entry("ReleaseReservation", INVENTORY_COMMANDS),
            java.util.Map.entry("StockReserved", INVENTORY_EVENTS),
            java.util.Map.entry("StockReservationFailed", INVENTORY_EVENTS),
            java.util.Map.entry("ReservationCommitted", INVENTORY_EVENTS),
            java.util.Map.entry("ReservationCommitFailed", INVENTORY_EVENTS),
            java.util.Map.entry("ReservationReleased", INVENTORY_EVENTS),
            java.util.Map.entry("StockLevelChanged", INVENTORY_EVENTS),
            java.util.Map.entry("OrderPaid", ORDER_EVENTS),
            java.util.Map.entry("OrderCancelled", ORDER_EVENTS),
            java.util.Map.entry("OrderShipped", ORDER_EVENTS));

    /** @throws IllegalArgumentException khi {@code type} chưa được khai báo */
    public static String forType(String type) {
        String topic = BY_TYPE.get(type);
        if (topic == null) {
            throw new IllegalArgumentException("Unknown message type: " + type);
        }
        return topic;
    }

    private Topics() {
    }
}
