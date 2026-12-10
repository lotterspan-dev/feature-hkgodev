package com.shopflow.identity.infrastructure.persistence.devdata;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;

/** Thiếu hoặc mật khẩu mẫu quá ngắn: dừng rõ ràng, không tạo tài khoản, không lộ giá trị. */
class DevSeedUsersMigrationTest {

    @Test
    void refusesMissingPassword() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new DevSeedUsersMigration("").migrate(null))
                .withMessageContaining("SHOPFLOW_DEV_SEED_PASSWORD");
    }

    @Test
    void refusesPasswordShorterThanEight() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new DevSeedUsersMigration("1234567").migrate(null))
                .withMessageNotContaining("1234567");
    }
}
