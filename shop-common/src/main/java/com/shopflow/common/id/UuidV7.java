package com.shopflow.common.id;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

/**
 * Sinh UUIDv7 (RFC 9562): 48 bit thời gian Unix ms, 4 bit phiên bản, 12 + 62 bit ngẫu nhiên.
 * Khóa chính do ứng dụng sinh (CLAUDE.md); tăng dần theo thời gian nên chèn vào B-tree InnoDB
 * ở cuối index, không tách trang ngẫu nhiên như UUIDv4.
 *
 * <p>Không bảo đảm đơn điệu trong cùng một mili giây (phần đó ngẫu nhiên), đủ cho khóa chính.
 */
public final class UuidV7 {

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    public static UUID generate() {
        return generate(Clock.systemUTC());
    }

    private static long lastMillis = -1;
    private static long counter;

    /**
     * Trong cùng một mili-giây, 12 bit {@code rand_a} là bộ đếm tăng dần (RFC 9562 mục 6.2, cách 1), nên id
     * sinh sau luôn lớn hơn. Outbox sắp theo {@code created_at, id}: các dòng ghi cùng mili-giây vẫn được
     * gửi đúng thứ tự ghi. Bộ đếm tràn thì mượn mili-giây kế tiếp.
     */
    public static UUID generate(Clock clock) {
        long millis = clock.millis();
        long randA;
        synchronized (UuidV7.class) {
            if (millis == lastMillis || (millis < lastMillis && lastMillis - millis < 2)) {
                millis = lastMillis;
                counter++;
                if (counter >= (1 << 12)) {
                    millis = ++lastMillis;
                    counter = 0;
                }
            } else {
                lastMillis = millis;
                counter = RANDOM.nextInt(1 << 10);   // chừa chỗ cho ít nhất 3072 id cùng mili-giây
            }
            randA = counter;
        }
        long randB = RANDOM.nextLong();
        long msb = (millis << 16) | 0x7000L | randA;
        long lsb = (randB & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(msb, lsb);
    }

    /** Thời điểm (ms) ghi trong một UUIDv7. */
    public static long timestampMillis(UUID uuid) {
        if (uuid.version() != 7) {
            throw new IllegalArgumentException("Not a UUIDv7: " + uuid);
        }
        return uuid.getMostSignificantBits() >>> 16;
    }
}
