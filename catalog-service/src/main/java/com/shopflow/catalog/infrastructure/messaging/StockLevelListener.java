package com.shopflow.catalog.infrastructure.messaging;

import java.time.Duration;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.ExponentialBackOff;

import com.shopflow.catalog.application.StockViewProjector;
import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.contracts.Topics;

/**
 * Nghe {@code inventory.events}, chỉ quan tâm StockLevelChanged (C4: catalog không có outbox). Listener chạy
 * trên thread consumer của Kafka (không phải event loop của WebFlux), nên chờ kết quả R2DBC ở đây không chặn
 * request nào; nhờ vậy offset chỉ commit sau khi stock_view đã ghi.
 */
@Component
public class StockLevelListener {

    private static final Logger log = LoggerFactory.getLogger(StockLevelListener.class);

    private final StockViewProjector projector;

    public StockLevelListener(StockViewProjector projector) {
        this.projector = projector;
    }

    @KafkaListener(topics = Topics.INVENTORY_EVENTS)
    public void on(ConsumerRecord<String, String> record) {
        var message = MessageEnvelopes.read(record.value());
        Boolean changed = projector.apply(message).block(Duration.ofSeconds(10));
        if (Boolean.TRUE.equals(changed)) {
            log.debug("stock_view updated for {}", record.key());
        }
    }

    /** Thử lại 1 s, 2 s, 4 s rồi chuyển sang DLT (8.5), như các service khác. */
    @Configuration(proxyBeanMethods = false)
    static class ErrorHandling {
        @Bean
        CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafka) {
            var dlt = new DeadLetterPublishingRecoverer(kafka,
                    (r, ex) -> new TopicPartition(r.topic() + Topics.DLT_SUFFIX, 0));
            var backOff = new ExponentialBackOff(1000, 2.0);
            backOff.setMaxAttempts(3);
            return com.shopflow.common.messaging.KafkaMessagingConfiguration.withPermanentFailures(
                    new DefaultErrorHandler((r, ex) -> {
                        log.error("Message moved to {}{}, key={}", r.topic(), Topics.DLT_SUFFIX, r.key(), ex);
                        dlt.accept(r, ex);
                    }, backOff));
        }
    }
}
