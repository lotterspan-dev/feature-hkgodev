package com.shopflow.order.infrastructure.persistence;

import java.time.Clock;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.id.UuidV7;
import com.shopflow.order.domain.port.OrderEventPublisher;

import tools.jackson.databind.json.JsonMapper;

/** Ghi message vào outbox trong transaction hiện tại; correlationId lấy từ MDC (C13). */
@Repository
public class OutboxOrderEvents implements OrderEventPublisher {

    private final EntityManager em;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxOrderEvents(EntityManager em, JsonMapper json, Clock clock) {
        this.em = em;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public void publish(UUID aggregateId, String type, Object payload) {
        em.persist(new OutboxEventEntity(UuidV7.generate(clock), aggregateId, type, json.writeValueAsString(payload),
                CorrelationIds.currentOrNew(), clock.instant()));
    }
}
