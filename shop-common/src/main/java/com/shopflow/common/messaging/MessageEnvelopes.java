package com.shopflow.common.messaging;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Đọc và ghi phong bì message (14.2). Mapper riêng, cấu hình <b>tường minh</b> bỏ qua trường lạ (14.5,
 * B4): không dựa vào mặc định của Boot hay Jackson, vì producer được thêm trường tùy chọn bất cứ lúc nào.
 */
public final class MessageEnvelopes {

    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private MessageEnvelopes() {
    }

    /** Phong bì đã nhận; {@code payload} đọc lười theo kiểu của từng loại message. */
    public record Incoming(UUID messageId, String type, Instant occurredAt, String correlationId, JsonNode payload) {

        public <T> T payload(Class<T> type) {
            return JSON.treeToValue(payload, type);
        }
    }

    /** @throws IllegalArgumentException khi thiếu trường bắt buộc của phong bì */
    public static Incoming read(String value) {
        JsonNode node = JSON.readTree(value);
        for (String field : new String[] {"messageId", "type", "occurredAt", "correlationId", "payload"}) {
            if (node.get(field) == null || node.get(field).isNull()) {
                throw new IllegalArgumentException("Envelope misses " + field);
            }
        }
        return new Incoming(UUID.fromString(node.get("messageId").asString()), node.get("type").asString(),
                Instant.parse(node.get("occurredAt").asString()), node.get("correlationId").asString(),
                node.get("payload"));
    }

    /** Ghép phong bì quanh payload JSON đã lưu ở outbox (giữ nguyên payload, không serialize lại). */
    public static String write(UUID messageId, String type, Instant occurredAt, String correlationId,
            String payloadJson) {
        ObjectNode node = JSON.createObjectNode();
        node.put("messageId", messageId.toString());
        node.put("type", type);
        node.put("occurredAt", occurredAt.toString());
        node.put("correlationId", correlationId);
        node.set("payload", JSON.readTree(payloadJson));
        return JSON.writeValueAsString(node);
    }
}
