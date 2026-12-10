package com.shopflow.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.domain.CommitResult;
import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.ReleaseResult;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.domain.ReservationStatus;
import com.shopflow.inventory.domain.ReserveResult;
import com.shopflow.inventory.support.InventoryITConfiguration;
import com.shopflow.inventory.support.StockProbe;

/** T04.2: cam kết và nhả hàng theo trạng thái (Detail Design 7.1 pha 4, 7.2, 7.3, 8.4). */
@SpringBootTest
@Import(InventoryITConfiguration.class)
class ReservationLifecycleIT {

    @Autowired ReservationService service;
    @Autowired StockProbe probe;
    @Autowired JdbcClient jdbc;

    private record Fixture(UUID variant, UUID order) {
    }

    /** on_hand 10, đơn giữ 3. */
    private Fixture reserved() {
        UUID a = probe.item(10);
        UUID orderId = UuidV7.generate();
        assertThat(service.reserve(orderId, List.of(new ReservationLine(a, 3)))).isInstanceOf(ReserveResult.Reserved.class);
        return new Fixture(a, orderId);
    }

    /** Movement của một loại; id UUIDv7 sinh cùng mili giây (đồng hồ cố định) nên không sắp theo id được. */
    private String lastMovement(UUID variant, String type) {
        return jdbc.sql("SELECT CONCAT(type, ':', quantity, ':', COALESCE(ref, '')) FROM stock_movements "
                + "WHERE variant_id = :id AND type = :type").param("id", variant.toString()).param("type", type)
                .query(String.class).single();
    }

    @Test
    void commitTakesStockOutOfBothOnHandAndReserved() {
        var f = reserved();

        var result = service.commit(f.order());

        assertThat(result).isInstanceOfSatisfying(CommitResult.Committed.class,
                c -> assertThat(c.reservation().status()).isEqualTo(ReservationStatus.COMMITTED));
        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(7, 0);
        assertThat(lastMovement(f.variant(), "COMMIT")).isEqualTo("COMMIT:3:" + f.order());
        assertThat(probe.reservationStatus(f.order())).isEqualTo("COMMITTED/-");
        assertThat(probe.ledger(f.variant(), 10)).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(7, 0);
    }

    @Test
    void commitTwiceDoesNotTakeStockTwice() {
        var f = reserved();
        service.commit(f.order());

        assertThat(service.commit(f.order())).isInstanceOf(CommitResult.AlreadyCommitted.class);
        assertThat(probe.level(f.variant()).onHand()).isEqualTo(7);
    }

    @Test
    void releaseOfActiveFreesReservedOnly() {
        var f = reserved();

        var result = service.release(f.order(), ReleaseReason.CUSTOMER_CANCELLED);

        assertThat(result).isInstanceOfSatisfying(ReleaseResult.Released.class,
                r -> assertThat(r.previous()).isEqualTo(ReservationStatus.ACTIVE));
        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(10, 0);
        assertThat(probe.reservationStatus(f.order())).isEqualTo("RELEASED/CUSTOMER_CANCELLED");
        assertThat(lastMovement(f.variant(), "RELEASE")).isEqualTo("RELEASE:3:" + f.order());
    }

    @Test
    void commitAfterReleaseReportsAlreadyReleased() {
        var f = reserved();
        service.release(f.order(), ReleaseReason.RESERVATION_EXPIRED);

        var result = service.commit(f.order());

        assertThat(result).isInstanceOfSatisfying(CommitResult.AlreadyReleased.class,
                r -> assertThat(r.reservation().releaseReason()).isEqualTo(ReleaseReason.RESERVATION_EXPIRED));
        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(10, 0);
    }

    /** Hủy đơn đã thanh toán (7.2): on_hand tăng đúng số đã mua, reserved giữ nguyên; lần hai không cộng thêm. */
    @Test
    void releaseOfCommittedRestoresOnHandOnce() {
        var f = reserved();
        UUID other = UuidV7.generate();
        service.reserve(other, List.of(new ReservationLine(f.variant(), 2)));   // reserved của đơn khác phải giữ nguyên
        service.commit(f.order());
        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(7, 2);

        var first = service.release(f.order(), ReleaseReason.ADMIN_CANCELLED);
        var second = service.release(f.order(), ReleaseReason.ADMIN_CANCELLED);

        assertThat(first).isInstanceOfSatisfying(ReleaseResult.Released.class,
                r -> assertThat(r.previous()).isEqualTo(ReservationStatus.COMMITTED));
        assertThat(second).isInstanceOf(ReleaseResult.AlreadyReleased.class);
        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(10, 2);
        assertThat(lastMovement(f.variant(), "ADJUST")).isEqualTo("ADJUST:3:ADMIN_CANCELLED order " + f.order());
        assertThat(probe.ledger(f.variant(), 10)).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(10, 2);
    }

    /** Hết hạn đến sau khi thanh toán thắng: không được trả hàng đã bán về kho (7.3). */
    @Test
    void expiryDoesNotUndoACommit() {
        var f = reserved();
        service.commit(f.order());

        assertThat(service.release(f.order(), ReleaseReason.RESERVATION_EXPIRED))
                .isInstanceOf(ReleaseResult.NotExpirable.class);
        assertThat(probe.level(f.variant()).onHand()).isEqualTo(7);
        assertThat(probe.reservationStatus(f.order())).isEqualTo("COMMITTED/-");
    }

    @Test
    void unknownOrderIsNotFound() {
        assertThat(service.commit(UuidV7.generate())).isInstanceOf(CommitResult.NotFound.class);
        assertThat(service.release(UuidV7.generate(), ReleaseReason.CUSTOMER_CANCELLED))
                .isInstanceOf(ReleaseResult.NotFound.class);
    }

    /** Cuộc đua thanh toán ↔ hết hạn (12, kịch bản 5): đúng một bên thắng, bất biến luôn đúng. */
    @RepeatedTest(15)
    void commitRacingExpiryHasExactlyOneWinner() throws Exception {
        var f = reserved();
        var results = ReservationServiceIT.runConcurrently(2, new java.util.concurrent.Callable<Object>() {
            final java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();

            @Override
            public Object call() {
                return n.getAndIncrement() == 0 ? service.commit(f.order())
                        : service.release(f.order(), ReleaseReason.RESERVATION_EXPIRED);
            }
        });

        var commit = results.stream().filter(r -> r instanceof CommitResult).findFirst().orElseThrow();
        var release = results.stream().filter(r -> r instanceof ReleaseResult).findFirst().orElseThrow();
        var level = probe.level(f.variant());
        if (commit instanceof CommitResult.Committed) {
            assertThat(release).isInstanceOf(ReleaseResult.NotExpirable.class);
            assertThat(level.onHand()).isEqualTo(7);
        } else {
            assertThat(commit).isInstanceOf(CommitResult.AlreadyReleased.class);
            assertThat(release).isInstanceOf(ReleaseResult.Released.class);
            assertThat(level.onHand()).isEqualTo(10);
        }
        assertThat(level.reserved()).isZero();
        assertThat(probe.ledger(f.variant(), 10)).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(level.onHand(), level.reserved());
    }

    /** Thanh toán ↔ khách hủy: bên nào trước thì hàng cuối cùng vẫn về kho đúng một lần. */
    @RepeatedTest(10)
    void commitRacingCancellationAlwaysEndsWithStockBack() throws Exception {
        var f = reserved();
        var n = new java.util.concurrent.atomic.AtomicInteger();
        ReservationServiceIT.runConcurrently(2, () -> n.getAndIncrement() == 0
                ? service.commit(f.order()) : service.release(f.order(), ReleaseReason.CUSTOMER_CANCELLED));

        assertThat(probe.level(f.variant())).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                .containsExactly(10, 0);
        assertThat(probe.reservationStatus(f.order())).isEqualTo("RELEASED/CUSTOMER_CANCELLED");
    }
}
