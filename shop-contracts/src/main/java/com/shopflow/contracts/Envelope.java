package com.shopflow.contracts;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Phong bì chung của mọi message Kafka (Detail Design 14.2, 14.5).
 *
 * <p>Quy tắc tương thích (14.5): chỉ thêm trường tùy chọn; consumer bỏ qua trường lạ;
 * đổi tên hoặc đổi nghĩa một trường thì tạo loại message mới (giá trị {@code type} mới).
 *
 * <p>Khóa Kafka (partition key) không nằm trong phong bì: mỗi loại message tự khai báo khóa
 * khi gửi ({@code orderId} hoặc {@code variantId}, xem 14.2 và câu hỏi C8 trong tasks/plan.md).
 *
 * @param messageId     id duy nhất của message; consumer dùng để chống xử lý trùng
 *                      ({@code processed_messages}, 8.3)
 * @param type          tên loại message, ví dụ {@code ReserveStock}, {@code StockReserved}
 * @param occurredAt    thời điểm sự kiện xảy ra, UTC
 * @param correlationId id xuyên suốt request gốc, đưa vào MDC khi consumer xử lý (18.1)
 * @param payload       nội dung riêng của từng loại message (record trong shop-contracts)
 * @param <T>           kiểu payload
 */
public record Envelope<T>(
        UUID messageId,
        String type,
        Instant occurredAt,
        String correlationId,
        T payload) {

    /** Chỉ kiểm tra trường bắt buộc, không chứa logic nghiệp vụ. */
    public Envelope {
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(payload, "payload");
        if (type.isBlank()) {
            throw new IllegalArgumentException("type must not be blank");
        }
        if (correlationId.isBlank()) {
            throw new IllegalArgumentException("correlationId must not be blank");
        }
    }
}
