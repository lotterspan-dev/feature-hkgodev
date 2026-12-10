package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Chuyển kiểu cho SQL viết tay qua JdbcClient: UUID gửi dạng chữ (MariaDB tự ép sang kiểu UUID),
 * thời điểm gửi dạng LocalDateTime UTC vì phiên kết nối đặt {@code time_zone = '+00:00'} (14.6).
 */
final class Sql {

    private Sql() {
    }

    static String uuid(UUID id) {
        return id.toString();
    }

    static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
