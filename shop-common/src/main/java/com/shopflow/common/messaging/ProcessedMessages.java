package com.shopflow.common.messaging;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Chống xử lý trùng (8.3, NFR-02): INSERT message_id vào processed_messages trong <b>cùng</b> transaction
 * xử lý. Message đã xử lý thì INSERT IGNORE không thêm dòng nào; nếu transaction xử lý rollback thì dòng
 * cũng mất, lần giao lại sẽ xử lý lại.
 */
public class ProcessedMessages {

    private final JdbcClient jdbc;

    public ProcessedMessages(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true nếu đây là lần đầu; phải gọi trong transaction đang mở */
    public boolean markProcessed(UUID messageId) {
        return jdbc.sql("INSERT IGNORE INTO processed_messages (message_id, processed_at) VALUES (:id, UTC_TIMESTAMP(6))")
                .param("id", messageId.toString())
                .update() == 1;
    }

    /** Ném trong transaction xử lý để rollback và bỏ qua message đã xử lý. */
    public static final class AlreadyProcessedException extends RuntimeException {
        public AlreadyProcessedException(UUID messageId) {
            super("Message already processed: " + messageId, null, false, false);
        }
    }
}
