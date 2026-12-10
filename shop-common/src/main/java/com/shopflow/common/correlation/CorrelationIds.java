package com.shopflow.common.correlation;

import java.util.UUID;

import org.slf4j.MDC;

/**
 * Correlation id của luồng xử lý hiện tại (Detail Design 6.5, 18.1), đọc từ MDC.
 *
 * <p>Filter HTTP và consumer Kafka (T12.1) đặt giá trị vào MDC. Khi chưa có (job, test, code chạy
 * trước T12.1) thì sinh mới, vì {@code outbox_events.correlation_id} và {@code audit_events.correlation_id}
 * là NOT NULL (C13, B1).
 */
public final class CorrelationIds {

    public static final String MDC_KEY = "correlationId";
    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_USER_KEY = "userId";
    public static final int MAX_LENGTH = 64;

    private static final java.util.regex.Pattern SAFE = java.util.regex.Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private CorrelationIds() {
    }

    public static String currentOrNew() {
        String current = MDC.get(MDC_KEY);
        return current == null || current.isBlank() ? newId() : current;
    }

    /** Giá trị từ client chỉ được dùng khi ngắn và an toàn cho log; ngược lại sinh mới. */
    public static String sanitize(String candidate) {
        return candidate != null && SAFE.matcher(candidate).matches() ? candidate : newId();
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
