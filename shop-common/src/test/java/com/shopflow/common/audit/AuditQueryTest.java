package com.shopflow.common.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/** T12.4: khoảng lọc audit tối đa 90 ngày, mặc định 7 ngày gần nhất. */
class AuditQueryTest {

    static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");

    @Test
    void defaultsToLastSevenDaysAndAcceptsExactlyNinety() {
        assertThat(AuditQuery.of(null, null, " ", null, 0, 50, NOW))
                .extracting(AuditQuery::from, AuditQuery::to, AuditQuery::action)
                .containsExactly(NOW.minus(Duration.ofDays(7)), NOW, null);
        assertThat(AuditQuery.of(NOW.minus(Duration.ofDays(90)), NOW, null, null, 0, 1, NOW).sql())
                .doesNotContain(":action").doesNotContain(":actorId").contains("ORDER BY occurred_at DESC");
    }

    @Test
    void rejectsRangesOverNinetyDaysOrReversed() {
        for (Instant from : new Instant[] {NOW.minus(Duration.ofDays(91)), NOW.plusSeconds(1)}) {
            assertThatThrownBy(() -> AuditQuery.of(from, NOW, null, null, 0, 50, NOW))
                    .isInstanceOfSatisfying(DomainException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }
}
