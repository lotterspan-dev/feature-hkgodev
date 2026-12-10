package com.shopflow.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hợp đồng phong bì message (Detail Design 14.2, 14.5).
 */
class EnvelopeTest {

    /** Payload mẫu chỉ dùng trong test, cùng hình dạng với ReserveStock (14.5). */
    record SamplePayload(UUID orderId, List<Line> lines, int ttlSeconds) {
        record Line(UUID variantId, int quantity) {}
    }

    private static final TypeReference<Envelope<SamplePayload>> SAMPLE_ENVELOPE = new TypeReference<>() {};

    /**
     * Giống cấu hình JsonMapper mà Spring Boot tạo cho service: bỏ qua trường lạ.
     * Quy tắc tương thích 14.5: "consumer bỏ qua trường lạ".
     */
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final UUID messageId = UUID.fromString("01938a6e-7c1a-7d2e-9b11-3f5a2c4d6e70");
    private final UUID orderId = UUID.fromString("01938a6e-7b00-7aaa-8bbb-111122223333");
    private final UUID variantId = UUID.fromString("01938a6e-7b00-7ccc-9ddd-444455556666");
    private final Instant occurredAt = Instant.parse("2026-12-07T09:15:30.123456Z");

    private Envelope<SamplePayload> sample() {
        return new Envelope<>(messageId, "ReserveStock", occurredAt, "corr-123",
                new SamplePayload(orderId, List.of(new SamplePayload.Line(variantId, 2)), 900));
    }

    @Test
    void roundTripKeepsEveryField() {
        Envelope<SamplePayload> original = sample();

        String json = mapper.writeValueAsString(original);
        Envelope<SamplePayload> read = mapper.readValue(json, SAMPLE_ENVELOPE);

        assertThat(read).isEqualTo(original);
    }

    @Test
    void wireFormatUsesDesignFieldNamesAndIsoUtcTimestamp() {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(sample()));

        assertThat(json.propertyNames()).containsExactlyInAnyOrder(
                "messageId", "type", "occurredAt", "correlationId", "payload");
        assertThat(json.get("messageId").asString()).isEqualTo(messageId.toString());
        assertThat(json.get("type").asString()).isEqualTo("ReserveStock");
        // Chuỗi ISO-8601 UTC, giữ micro giây (DATETIME(6)), không phải số epoch.
        assertThat(json.get("occurredAt").isString()).isTrue();
        assertThat(json.get("occurredAt").asString()).isEqualTo("2026-12-07T09:15:30.123456Z");
        assertThat(json.get("payload").get("orderId").asString()).isEqualTo(orderId.toString());
    }

    @Test
    void readsVersion1SampleJson() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/contracts/envelope-v1.json")) {
            assertThat(in).as("mẫu JSON phiên bản 1").isNotNull();

            Envelope<SamplePayload> read = mapper.readValue(in, SAMPLE_ENVELOPE);

            assertThat(read).isEqualTo(sample());
        }
    }

    @Test
    void ignoresUnknownFieldsAddedByNewerProducers() {
        String json = """
                {"messageId":"%s","type":"ReserveStock","occurredAt":"2026-12-07T09:15:30.123456Z",
                 "correlationId":"corr-123","schemaHint":"v2",
                 "payload":{"orderId":"%s","lines":[{"variantId":"%s","quantity":2,"note":"x"}],
                            "ttlSeconds":900,"priority":"HIGH"}}
                """.formatted(messageId, orderId, variantId);

        assertThat(mapper.readValue(json, SAMPLE_ENVELOPE)).isEqualTo(sample());
    }

    @Test
    void rejectsMissingRequiredFields() {
        SamplePayload payload = sample().payload();

        assertThatNullPointerException().isThrownBy(() ->
                new Envelope<>(null, "ReserveStock", occurredAt, "corr-123", payload));
        assertThatNullPointerException().isThrownBy(() ->
                new Envelope<>(messageId, null, occurredAt, "corr-123", payload));
        assertThatNullPointerException().isThrownBy(() ->
                new Envelope<>(messageId, "ReserveStock", null, "corr-123", payload));
        assertThatNullPointerException().isThrownBy(() ->
                new Envelope<>(messageId, "ReserveStock", occurredAt, null, payload));
        assertThatNullPointerException().isThrownBy(() ->
                new Envelope<SamplePayload>(messageId, "ReserveStock", occurredAt, "corr-123", null));
    }

    @Test
    void rejectsBlankTypeAndCorrelationId() {
        SamplePayload payload = sample().payload();

        assertThatIllegalArgumentException().isThrownBy(() ->
                new Envelope<>(messageId, " ", occurredAt, "corr-123", payload));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Envelope<>(messageId, "ReserveStock", occurredAt, "", payload));
    }
}
