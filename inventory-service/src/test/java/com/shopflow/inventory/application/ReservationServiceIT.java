package com.shopflow.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReservationStatus;
import com.shopflow.inventory.domain.ReserveResult;
import com.shopflow.inventory.domain.Shortage;
import com.shopflow.inventory.support.InventoryITConfiguration;
import com.shopflow.inventory.support.MutableClock;
import com.shopflow.inventory.support.StockProbe;

/** T04.1: giữ hàng all-or-nothing trên MariaDB thật (Detail Design 7.1 pha 2, 8.1, FR-07). */
@SpringBootTest
@Import(InventoryITConfiguration.class)
class ReservationServiceIT {

    @Autowired ReservationService service;
    @Autowired StockProbe probe;
    @Autowired MutableClock clock;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void resetClock() {
        clock.set(InventoryITConfiguration.START);
    }

    @Test
    void fr07OneShortLineLeavesEverythingUntouched() {
        // A còn 1, B còn 5; đặt 2 A và 1 B
        UUID a = probe.item(1), b = probe.item(5);
        var beforeA = probe.level(a);
        var beforeB = probe.level(b);
        UUID orderId = UuidV7.generate();

        ReserveResult result = service.reserve(orderId, List.of(new ReservationLine(a, 2), new ReservationLine(b, 1)));

        assertThat(result).isEqualTo(new ReserveResult.Rejected(List.of(new Shortage(a, 2, 1))));
        assertThat(probe.level(a)).isEqualTo(beforeA);
        assertThat(probe.level(b)).as("B đã được UPDATE trước khi A thất bại, phải rollback").isEqualTo(beforeB);
        assertThat(probe.reservationStatus(orderId)).as("không có reservation dở dang").isEqualTo("none");
        assertThat(probe.count("stock_movements", "variant_id", b)).isZero();
        assertThat(probe.count("outbox_events", "aggregate_id", b)).isZero();
    }

    @Test
    void shortageOnTheLastLockedLineAlsoRollsBackEarlierLines() {
        // Thứ tự khóa theo variant_id: tạo z sau nên z > y; z thiếu, y đã bị UPDATE trước đó
        UUID y = probe.item(5), z = probe.item(0);
        assertThat(y.toString()).isLessThan(z.toString());

        var result = service.reserve(UuidV7.generate(), List.of(new ReservationLine(z, 1), new ReservationLine(y, 3)));

        assertThat(result).isEqualTo(new ReserveResult.Rejected(List.of(new Shortage(z, 1, 0))));
        assertThat(probe.level(y).reserved()).isZero();
    }

    @Test
    void reportsEveryShortLine() {
        UUID a = probe.item(1), b = probe.item(0), c = probe.item(9);

        var result = (ReserveResult.Rejected) service.reserve(UuidV7.generate(), List.of(
                new ReservationLine(a, 2), new ReservationLine(b, 1), new ReservationLine(c, 1)));

        assertThat(result.shortages()).containsExactlyInAnyOrder(new Shortage(a, 2, 1), new Shortage(b, 1, 0));
    }

    @Test
    void unknownVariantIsAShortageWithNothingAvailable() {
        UUID known = probe.item(5), unknown = UuidV7.generate();

        var result = service.reserve(UuidV7.generate(), List.of(new ReservationLine(known, 1), new ReservationLine(unknown, 1)));

        assertThat(result).isEqualTo(new ReserveResult.Rejected(List.of(new Shortage(unknown, 1, 0))));
        assertThat(probe.level(known).reserved()).isZero();
    }

    @Test
    void successReservesEveryLineWithTtlFromInjectedClock() {
        UUID a = probe.item(3), b = probe.item(5);
        UUID orderId = UuidV7.generate();

        var result = (ReserveResult.Reserved) service.reserve(orderId,
                List.of(new ReservationLine(a, 3), new ReservationLine(b, 2)));

        Instant expected = InventoryITConfiguration.START.plus(Duration.ofMinutes(15));
        assertThat(result.reservation().expiresAt()).isEqualTo(expected);
        assertThat(result.reservation().status()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(jdbc.sql("SELECT CAST(expires_at AS CHAR) FROM reservations WHERE order_id = :o")
                .param("o", orderId.toString()).query(String.class).single()).isEqualTo("2026-12-08 03:15:00.000000");
        assertThat(probe.level(a)).isEqualTo(new StockProbe.Level(3, 3, 1));
        assertThat(probe.level(b)).isEqualTo(new StockProbe.Level(5, 2, 1));
        assertThat(probe.ledger(b, 5)).isEqualTo(new StockProbe.Level(5, 2, -1));
        assertThat(jdbc.sql("SELECT payload FROM outbox_events WHERE aggregate_id = :id")
                .param("id", a.toString()).query(String.class).single())
                .contains("\"available\":0", "\"version\":1");
    }

    @Test
    void ttlFromTheCommandOverridesTheDefault() {
        UUID a = probe.item(3);
        clock.advance(Duration.ofHours(1));

        var result = (ReserveResult.Reserved) service.reserve(UuidV7.generate(), List.of(new ReservationLine(a, 1)),
                Duration.ofSeconds(30));

        assertThat(result.reservation().expiresAt()).isEqualTo(clock.instant().plusSeconds(30));
    }

    @Test
    void sameOrderTwiceDoesNotReserveMore() {
        UUID a = probe.item(10);
        UUID orderId = UuidV7.generate();
        var first = (ReserveResult.Reserved) service.reserve(orderId, List.of(new ReservationLine(a, 4)));

        var second = service.reserve(orderId, List.of(new ReservationLine(a, 4)));

        assertThat(second).isEqualTo(new ReserveResult.AlreadyReserved(first.reservation()));
        assertThat(probe.level(a).reserved()).isEqualTo(4);
        assertThat(probe.count("stock_movements", "variant_id", a)).isEqualTo(1);
    }

    @Test
    void concurrentDuplicatesOfOneOrderReserveOnce() throws Exception {
        UUID a = probe.item(100);
        UUID orderId = UuidV7.generate();
        var results = runConcurrently(16, () -> service.reserve(orderId, List.of(new ReservationLine(a, 5))));

        assertThat(results).filteredOn(r -> r instanceof ReserveResult.Reserved).hasSize(1);
        assertThat(results).filteredOn(r -> r instanceof ReserveResult.AlreadyReserved).hasSize(15);
        assertThat(probe.level(a).reserved()).isEqualTo(5);
        assertThat(probe.count("reservations", "order_id", orderId)).isEqualTo(1);
    }

    /** Hai nhóm đơn giữ A, B theo thứ tự ngược nhau: sắp theo variant_id nên không có vòng chờ. */
    @Test
    void oppositeLineOrderDoesNotDeadlock() throws Exception {
        UUID a = probe.item(1000), b = probe.item(1000);
        var counter = new java.util.concurrent.atomic.AtomicInteger();
        var results = runConcurrently(40, () -> service.reserve(UuidV7.generate(),
                counter.getAndIncrement() % 2 == 0
                        ? List.of(new ReservationLine(a, 1), new ReservationLine(b, 1))
                        : List.of(new ReservationLine(b, 1), new ReservationLine(a, 1))));

        assertThat(results).allMatch(r -> r instanceof ReserveResult.Reserved);
        assertThat(probe.level(a).reserved()).isEqualTo(40);
        assertThat(probe.level(b).reserved()).isEqualTo(40);
    }

    /** Bán quá tồn: 40 đơn khác nhau cùng tranh 10 cái thì đúng 10 đơn giữ được, số còn lại bị từ chối. */
    @Test
    void concurrentOrdersNeverOversell() throws Exception {
        UUID a = probe.item(10);
        var results = runConcurrently(40, () -> service.reserve(UuidV7.generate(), List.of(new ReservationLine(a, 1))));

        assertThat(results).filteredOn(r -> r instanceof ReserveResult.Reserved).hasSize(10);
        assertThat(results).filteredOn(r -> r instanceof ReserveResult.Rejected).hasSize(30);
        assertThat(probe.level(a).reserved()).isEqualTo(10);
        assertThat(probe.level(a).onHand()).isEqualTo(10);
    }

    static <T> List<T> runConcurrently(int threads, java.util.concurrent.Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            var start = new CountDownLatch(1);
            var futures = new ArrayList<Future<T>>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            var results = new ArrayList<T>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
