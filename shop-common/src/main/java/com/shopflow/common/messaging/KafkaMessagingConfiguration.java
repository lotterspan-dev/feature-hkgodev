package com.shopflow.common.messaging;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.util.backoff.ExponentialBackOff;

import com.shopflow.contracts.Topics;

/**
 * Cấu hình Kafka chung cho service servlet (inventory, order): service dùng bằng {@code @Import}.
 * Consumer thử lại 3 lần, chờ 1 s, 2 s, 4 s; vẫn lỗi thì chuyển sang {@code <topic>.DLT} (8.5).
 * Boot gắn {@link CommonErrorHandler} này vào container factory mặc định.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class KafkaMessagingConfiguration {

    private static final Logger log = LoggerFactory.getLogger(KafkaMessagingConfiguration.class);

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
        var dlt = new DeadLetterPublishingRecoverer(kafka,
                (record, ex) -> new TopicPartition(record.topic() + Topics.DLT_SUFFIX, 0));
        var backOff = new ExponentialBackOff(1000, 2.0);
        backOff.setMaxAttempts(3);
        return withPermanentFailures(new DefaultErrorHandler((record, ex) -> {
            log.error("Message moved to {}{}, key={} correlationId={}", record.topic(),
                    Topics.DLT_SUFFIX, record.key(), correlationId(record.value()), ex);
            dlt.accept(record, ex);
        }, backOff));
    }

    /**
     * Lỗi dữ liệu của chính message (JSON hỏng, thiếu trường bắt buộc, sai kiểu) không bao giờ tự hết khi thử lại:
     * đưa thẳng vào DLT để không chặn partition 7 giây mỗi message. Lỗi tạm thời (DB, mạng) vẫn thử lại 1-2-4 s.
     */
    public static DefaultErrorHandler withPermanentFailures(DefaultErrorHandler handler) {
        handler.addNotRetryableExceptions(IllegalArgumentException.class, NullPointerException.class,
                ClassCastException.class, tools.jackson.core.JacksonException.class,
                org.springframework.dao.InvalidDataAccessApiUsageException.class);
        return handler;
    }

    private static String correlationId(Object value) {
        try {
            return MessageEnvelopes.read(String.valueOf(value)).correlationId();
        } catch (RuntimeException e) {
            return "unknown";
        }
    }

    @Bean
    ProcessedMessages processedMessages(JdbcClient jdbc) {
        return new ProcessedMessages(jdbc);
    }

    /** Tắt bằng {@code outbox.publisher.enabled=false} (test không có Kafka). */
    @Bean
    @ConditionalOnProperty(name = "outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
    OutboxPublisher outboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            TransactionOperations transactions) {
        return new OutboxPublisher(jdbc, kafka, transactions);
    }
}
