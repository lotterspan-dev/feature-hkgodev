package com.shopflow.inventory.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.RollbackException;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.LocalMariaDbConfiguration;
import com.shopflow.inventory.domain.MovementType;
import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReservationStatus;
import com.shopflow.inventory.domain.StockMovement;
import com.shopflow.inventory.domain.port.Reservations;

/** T03.1: entity và repository trên MariaDB thật (MariaDB cài sẵn), không H2. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({LocalMariaDbConfiguration.class, JpaReservations.class, JpaStockMovements.class, JdbcInventoryItems.class})
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class InventoryRepositoryIT {

    private static final Instant NOW = Instant.parse("2026-12-08T03:00:00.123456Z");

    @Autowired JpaReservations reservations;
    @Autowired JpaStockMovements movements;
    @Autowired JdbcInventoryItems items;
    @Autowired EntityManager em;
    @Autowired EntityManagerFactory emf;
    @Autowired JdbcClient jdbc;

    private UUID newItem(int onHand) {
        UUID id = UuidV7.generate();
        items.receive(id, "SKU-" + id.toString().substring(24).toUpperCase(), onHand, NOW);
        return id;
    }

    private Reservation reservation(UUID orderId, UUID... variants) {
        var lines = java.util.Arrays.stream(variants).map(v -> new ReservationLine(v, 2)).toList();
        return new Reservation(UuidV7.generate(), orderId, ReservationStatus.ACTIVE, null,
                NOW.plus(15, ChronoUnit.MINUTES), NOW, lines);
    }

    @Test
    void savesReservationWithLinesInOnePersistAndReadsBackWithOneQuery() {
        UUID a = newItem(10), b = newItem(10), c = newItem(10);
        UUID orderId = UuidV7.generate();
        Reservation saved = reservation(orderId, c, a, b);

        reservations.insert(saved);
        em.clear();

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        Reservation read = reservations.findByOrderId(orderId).orElseThrow();

        assertThat(read).isEqualTo(saved);
        assertThat(read.lines()).hasSize(3);
        assertThat(stats.getPrepareStatementCount()).as("no N+1 when reading lines").isEqualTo(1);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM reservation_lines WHERE reservation_id = :id")
                .param("id", saved.id().toString()).query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void instantsRoundTripInUtcWithMicroseconds() {
        UUID orderId = UuidV7.generate();
        reservations.insert(reservation(orderId, newItem(5)));

        String stored = jdbc.sql("SELECT CAST(created_at AS CHAR) FROM reservations WHERE order_id = :o")
                .param("o", orderId.toString()).query(String.class).single();

        assertThat(stored).isEqualTo("2026-12-08 03:00:00.123456");
    }

    @Test
    void secondReservationForTheSameOrderIsADuplicate() {
        UUID orderId = UuidV7.generate();
        UUID a = newItem(5);
        reservations.insert(reservation(orderId, a));

        assertThatThrownBy(() -> reservations.insert(reservation(orderId, a)))
                .isInstanceOf(Reservations.DuplicateReservationException.class);
    }

    @Test
    void lockByOrderIdReadsAndStatusChangePersists() {
        UUID orderId = UuidV7.generate();
        Reservation r = reservation(orderId, newItem(5));
        reservations.insert(r);

        assertThat(reservations.lockByOrderId(orderId)).contains(r);
        reservations.updateStatus(r.id(), ReservationStatus.RELEASED, ReleaseReason.CUSTOMER_CANCELLED, NOW);
        em.flush();
        em.clear();

        Reservation read = reservations.findByOrderId(orderId).orElseThrow();
        assertThat(read.status()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(read.releaseReason()).isEqualTo(ReleaseReason.CUSTOMER_CANCELLED);
    }

    @Test
    void movementsAreAppendOnly() {
        UUID a = newItem(5);
        var m = new StockMovement(UuidV7.generate(), a, MovementType.ADJUST, -2, "x".repeat(200), NOW);
        movements.append(m);
        em.flush();
        em.clear();

        StockMovementEntity read = em.find(StockMovementEntity.class, m.id());
        assertThat(read.toDomain()).isEqualTo(m);
        assertThat(read.getClass().isAnnotationPresent(org.hibernate.annotations.Immutable.class)).isTrue();
    }

    @Test
    void receiveCreatesThenAddsAndBumpsVersion() {
        UUID a = UuidV7.generate();

        assertThat(items.receive(a, "SKU-A", 5, NOW)).satisfies(i -> {
            assertThat(i.onHand()).isEqualTo(5);
            assertThat(i.version()).isZero();
        });
        assertThat(items.receive(a, "SKU-A", 10, NOW)).satisfies(i -> {
            assertThat(i.onHand()).isEqualTo(15);
            assertThat(i.version()).isEqualTo(1);
        });
    }

    @Test
    void reservedNeverExceedsOnHandEvenForRawUpdates() {
        UUID a = newItem(1);
        assertThat(items.commit(a, 1, NOW)).as("nothing reserved to commit").isFalse();
        assertThat(items.releaseReserved(a, 1, NOW)).isFalse();
        assertThat(items.find(a).orElseThrow().onHand()).isEqualTo(1);
    }

    /** Hai transaction cùng sửa một InventoryItem qua entity: bên commit sau nhận OptimisticLockException. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentEntityUpdatesConflictOnVersion() {
        UUID a = UuidV7.generate();
        jdbc.sql("INSERT INTO inventory_items (variant_id, sku, on_hand, reserved, version, created_at, updated_at) "
                + "VALUES (:id, 'SKU-OPT', 5, 0, 0, NOW(6), NOW(6))").param("id", a.toString()).update();

        EntityManager first = emf.createEntityManager();
        EntityManager second = emf.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            first.find(InventoryItemEntity.class, a).changeOnHand(7, NOW);
            second.find(InventoryItemEntity.class, a).changeOnHand(9, NOW);

            first.getTransaction().commit();
            assertThatThrownBy(() -> second.getTransaction().commit())
                    .isInstanceOf(RollbackException.class)
                    .hasCauseInstanceOf(OptimisticLockException.class);
        } finally {
            if (second.getTransaction().isActive()) {
                second.getTransaction().rollback();
            }
            first.close();
            second.close();
        }
        assertThat(items.find(a).orElseThrow()).satisfies(i -> {
            assertThat(i.onHand()).isEqualTo(7);
            assertThat(i.version()).isEqualTo(1);
        });
    }

    @Test
    void clockHelperIsUtc() {
        assertThat(Clock.systemUTC().getZone()).isEqualTo(ZoneOffset.UTC);
        assertThat(List.of(Sql.utc(NOW).toString())).containsExactly("2026-12-08T03:00:00.123456");
    }
}
