package com.shopflow.inventory.infrastructure.messaging;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.messaging.MessageEnvelopes;
import com.shopflow.contracts.Topics;
import com.shopflow.inventory.application.InventoryCommandHandler;

/** Nghe {@code inventory.commands}; correlationId của phong bì vào MDC để log và outbox dùng lại (18.1, C13). */
@Component
public class InventoryCommandListener {

    private final InventoryCommandHandler handler;

    public InventoryCommandListener(InventoryCommandHandler handler) {
        this.handler = handler;
    }

    @KafkaListener(topics = Topics.INVENTORY_COMMANDS)
    public void on(ConsumerRecord<String, String> record) {
        var message = MessageEnvelopes.read(record.value());
        MDC.put(CorrelationIds.MDC_KEY, message.correlationId());
        try {
            handler.handle(message);
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }
    }
}
