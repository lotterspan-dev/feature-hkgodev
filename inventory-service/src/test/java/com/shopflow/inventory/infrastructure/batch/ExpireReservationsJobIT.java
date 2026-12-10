package com.shopflow.inventory.infrastructure.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.shopflow.common.id.UuidV7;
import com.shopflow.inventory.application.ReservationService;
import com.shopflow.inventory.domain.ReservationLine;
import com.shopflow.inventory.support.InventoryITConfiguration;
import com.shopflow.inventory.support.MutableClock;
import com.shopflow.inventory.support.StockProbe;

/** T13.1, FR-10: job nhả reservation ACTIVE quá hạn, không đụng COMMITTED, chạy lại không nhả hai lần. */
@SpringBootTest
@Import(InventoryITConfiguration.class)
class ExpireReservationsJobIT {

    @Autowired ExpireReservationsJob.Launcher launcher;
    @Autowired ReservationService service;
    @Autowired StockProbe probe;
    @Autowired MutableClock clock;
    @Autowired JdbcClient jdbc;

    @Test
    void releasesExpiredActiveOnlyAndRerunIsNoop() throws Exception {
        var before = clock.instant();
        try {
            UUID variant = probe.item(10);
            UUID expired = UuidV7.generate();
            UUID paid = UuidV7.generate();
            UUID fresh = UuidV7.generate();
            service.reserve(expired, List.of(new ReservationLine(variant, 3)), Duration.ofMinutes(15));
            service.reserve(paid, List.of(new ReservationLine(variant, 2)), Duration.ofMinutes(15));
            service.commit(paid);
            clock.advance(Duration.ofMinutes(10));
            service.reserve(fresh, List.of(new ReservationLine(variant, 1)), Duration.ofMinutes(15));
            clock.advance(Duration.ofMinutes(6));                          // expired: quá hạn 1 phút; fresh còn 9 phút

            assertThat(launcher.run().getStatus()).isEqualTo(BatchStatus.COMPLETED);

            assertThat(probe.reservationStatus(expired)).isEqualTo("RELEASED/RESERVATION_EXPIRED");
            assertThat(probe.reservationStatus(paid)).isEqualTo("COMMITTED/-");
            assertThat(probe.reservationStatus(fresh)).isEqualTo("ACTIVE/-");
            assertThat(probe.level(variant)).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                    .containsExactly(8, 1);
            assertThat(outbox(expired)).isEqualTo(1);

            assertThat(launcher.run().getStatus()).isEqualTo(BatchStatus.COMPLETED);
            assertThat(outbox(expired)).isEqualTo(1);
            assertThat(probe.level(variant).reserved()).isEqualTo(1);
            assertThat(probe.ledger(variant, 10)).extracting(StockProbe.Level::onHand, StockProbe.Level::reserved)
                    .containsExactly(8, 1);
        } finally {
            clock.set(before);
        }
    }

    private int outbox(UUID orderId) {
        return jdbc.sql("SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = :id AND type = 'ReservationReleased'")
                .param("id", orderId.toString()).query(Integer.class).single();
    }
}
