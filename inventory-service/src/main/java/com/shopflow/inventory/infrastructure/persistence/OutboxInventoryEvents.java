package com.shopflow.inventory.infrastructure.persistence;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.id.UuidV7;
import com.shopflow.contracts.inventory.ReservationEvents;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationCommitFailed;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationCommitted;
import com.shopflow.contracts.inventory.ReservationEvents.ReservationReleased;
import com.shopflow.contracts.inventory.ReservationEvents.StockReservationFailed;
import com.shopflow.contracts.inventory.ReservationEvents.StockReserved;
import com.shopflow.contracts.inventory.StockLevelChanged;
import com.shopflow.inventory.domain.InventoryItem;
import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.Shortage;
import com.shopflow.inventory.domain.port.InventoryEvents;

import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi sự kiện (StockLevelChanged khóa variantId; kết quả reservation khóa orderId) vào {@code outbox_events} trong transaction hiện tại (8.2). Khóa Kafka là
 * {@code aggregate_id}: StockLevelChanged dùng variantId (C8, 14.5). correlationId lấy từ MDC (C13).
 */
@Repository
public class OutboxInventoryEvents implements InventoryEvents {

    private final EntityManager em;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxInventoryEvents(EntityManager em, JsonMapper json, Clock clock) {
        this.em = em;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public void stockLevelChanged(InventoryItem item) {
        write(item.variantId(), StockLevelChanged.TYPE, new StockLevelChanged(item.variantId(), item.onHand(),
                item.reserved(), item.available(), item.version()));
    }

    @Override
    public void stockReserved(Reservation r) {
        write(r.orderId(), StockReserved.TYPE, new StockReserved(r.orderId(), r.id(), r.expiresAt()));
    }

    @Override
    public void stockReservationFailed(UUID orderId, List<Shortage> shortages) {
        write(orderId, StockReservationFailed.TYPE, new StockReservationFailed(orderId, shortages.stream()
                .map(s -> new ReservationEvents.Shortage(s.variantId(), s.requested(), s.available())).toList()));
    }

    @Override
    public void reservationCommitted(UUID orderId) {
        write(orderId, ReservationCommitted.TYPE, new ReservationCommitted(orderId));
    }

    @Override
    public void reservationCommitFailed(UUID orderId, String cause) {
        write(orderId, ReservationCommitFailed.TYPE, new ReservationCommitFailed(orderId, cause));
    }

    @Override
    public void reservationReleased(UUID orderId, ReleaseReason reason) {
        write(orderId, ReservationReleased.TYPE, new ReservationReleased(orderId, reason.name()));
    }

    private void write(UUID aggregateId, String type, Object payload) {
        em.persist(new OutboxEventEntity(UuidV7.generate(clock), aggregateId, type, json.writeValueAsString(payload),
                CorrelationIds.currentOrNew(), clock.instant()));
    }
}
