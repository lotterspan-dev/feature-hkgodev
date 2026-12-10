package com.shopflow.order.infrastructure.messaging;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.common.messaging.ProcessedMessages.AlreadyProcessedException;
import com.shopflow.contracts.Topics;
import com.shopflow.contracts.inventory.StockLevelChanged;
import com.shopflow.order.application.OrderSagaCoordinator;

/** Nghe {@code inventory.events} cho saga; correlationId của phong bì vào MDC (18.1, C13). */
@Component
public class InventoryEventListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventListener.class);

    private final OrderSagaCoordinator saga;

    public InventoryEventListener(OrderSagaCoordinator saga) {
        this.saga = saga;
    }

    @KafkaListener(topics = Topics.INVENTORY_EVENTS)
    public void on(ConsumerRecord<String, String> record) {
        var message = MessageEnvelopes.read(record.value());
        if (StockLevelChanged.TYPE.equals(message.type())) {
            return;   // dành cho catalog; không cần ghi processed_messages
        }
        MDC.put(CorrelationIds.MDC_KEY, message.correlationId());
        try {
            saga.handle(message);
        } catch (AlreadyProcessedException e) {
            log.info("Skipping duplicate message {} ({})", message.messageId(), message.type());
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }
    }
}
