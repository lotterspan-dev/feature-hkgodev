package com.shopflow.inventory.application;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;

/**
 * Chạy lại cả transaction khi DB báo deadlock (1213) hoặc hết giờ chờ khóa (1205), tối đa 3 lần thử lại
 * với backoff ngẫu nhiên (Detail Design 8.1, 14.6). Spring đổi hai mã đó thành
 * {@link PessimisticLockingFailureException}. Không thử lại lỗi khác: lỗi nghiệp vụ không tự hết khi chạy lại.
 *
 * <p>Gọi bên ngoài transaction: thử lại bên trong một transaction đã bị DB rollback là vô nghĩa.
 */
final class LockRetry {

    static final int MAX_RETRIES = 3;
    private static final Logger log = LoggerFactory.getLogger(LockRetry.class);

    private LockRetry() {
    }

    static <T> T run(String operation, Supplier<T> transaction) {
        for (int attempt = 0; ; attempt++) {
            try {
                return transaction.get();
            } catch (PessimisticLockingFailureException e) {
                if (attempt >= MAX_RETRIES) {
                    log.warn("{} gave up after {} retries: {}", operation, MAX_RETRIES, e.getMessage());
                    throw e;
                }
                log.info("{} hit a lock conflict, retry {}/{}", operation, attempt + 1, MAX_RETRIES);
                backoff(attempt);
            }
        }
    }

    private static void backoff(int attempt) {
        long millis = ThreadLocalRandom.current().nextLong(5, 25) * (attempt + 1);
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while backing off", e);
        }
    }
}
