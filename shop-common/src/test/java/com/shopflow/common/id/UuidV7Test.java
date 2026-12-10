package com.shopflow.common.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UuidV7Test {

    @Test
    void hasVersion7AndRfcVariant() {
        UUID id = UuidV7.generate();

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void carriesTheClockTimestamp() {
        Instant now = Instant.parse("2026-12-08T10:15:30.123Z");

        UUID id = UuidV7.generate(Clock.fixed(now, ZoneOffset.UTC));

        assertThat(UuidV7.timestampMillis(id)).isEqualTo(now.toEpochMilli());
    }

    @Test
    void laterMillisecondSortsAfterEarlierAsText() {
        Instant t = Instant.parse("2026-12-08T10:15:30Z");
        UUID earlier = UuidV7.generate(Clock.fixed(t, ZoneOffset.UTC));
        UUID later = UuidV7.generate(Clock.fixed(t.plusMillis(1), ZoneOffset.UTC));

        assertThat(later.toString()).isGreaterThan(earlier.toString());
    }

    @Test
    void isUniqueWithinTheSameMillisecond() {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-08T10:15:30Z"), ZoneOffset.UTC);
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            ids.add(UuidV7.generate(fixed));
        }
        assertThat(ids).hasSize(10_000);
    }

    @Test
    void rejectsOtherVersionsWhenReadingTimestamp() {
        assertThatIllegalArgumentException().isThrownBy(() -> UuidV7.timestampMillis(UUID.randomUUID()));
    }
}
