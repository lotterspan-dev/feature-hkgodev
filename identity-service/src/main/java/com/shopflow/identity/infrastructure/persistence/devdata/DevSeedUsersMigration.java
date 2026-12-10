package com.shopflow.identity.infrastructure.persistence.devdata;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;

import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Tài khoản mẫu cho profile dev (Detail Design 18.4): 1 ADMIN, 2 CUSTOMER.
 *
 * <p>Viết bằng Java thay vì SQL vì mật khẩu không được nằm trong repo: giá trị lấy từ
 * {@code SHOPFLOW_DEV_SEED_PASSWORD} (deploy/.env) và được băm BCrypt cost 10 (9.1) lúc chạy.
 * Quy tắc mật khẩu giống đăng ký: tối thiểu 8 ký tự (4.1, 6.6).
 *
 * <p>Ở profile dev, ADMIN đến từ migration này; ở môi trường khác ADMIN đầu tiên đến từ
 * AdminBootstrap (6.10). Hai đường không dùng cùng lúc: AdminBootstrap chỉ tạo khi chưa có ADMIN.
 *
 * <p>Flyway nhận bean {@link JavaMigration} của Spring; chỉ tồn tại ở profile dev.
 */
@Component
@Profile("dev")
class DevSeedUsersMigration implements JavaMigration {

    static final int MIN_PASSWORD_LENGTH = 8;

    /** Id cố định để dữ liệu mẫu ở service khác (orders.customer_id) có thể trỏ tới. */
    static final List<SeedUser> USERS = List.of(
            new SeedUser("01938000-0000-7000-8000-000000000001", "admin@shopflow.local", "Quản trị viên mẫu", "ADMIN"),
            new SeedUser("01938000-0000-7000-8000-000000000002", "customer1@shopflow.local", "Khách hàng mẫu 1", "CUSTOMER"),
            new SeedUser("01938000-0000-7000-8000-000000000003", "customer2@shopflow.local", "Khách hàng mẫu 2", "CUSTOMER"));

    private final String password;

    DevSeedUsersMigration(@Value("${shopflow.dev-seed.password:}") String password) {
        this.password = password;
    }

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("100");
    }

    @Override
    public String getDescription() {
        return "dev seed users";
    }

    /** Cố định: hash BCrypt có salt ngẫu nhiên nên không dùng làm checksum được. */
    @Override
    public Integer getChecksum() {
        return 18_04_2026;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws Exception {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            // Không ghi giá trị mật khẩu vào thông báo lỗi hay log.
            throw new IllegalStateException("Profile dev cần SHOPFLOW_DEV_SEED_PASSWORD (tối thiểu "
                    + MIN_PASSWORD_LENGTH + " ký tự) trong deploy/.env để tạo tài khoản mẫu (Detail Design 18.4).");
        }
        String hash = new BCryptPasswordEncoder(10).encode(password);
        Connection connection = context.getConnection();
        try (PreparedStatement user = connection.prepareStatement("""
                     INSERT INTO users (id, email, password_hash, full_name, enabled, created_at, updated_at)
                     VALUES (?, ?, ?, ?, TRUE, '2026-12-01 00:00:00.000000', '2026-12-01 00:00:00.000000')""");
             PreparedStatement role = connection.prepareStatement(
                     "INSERT INTO user_roles (user_id, role) VALUES (?, ?)")) {
            for (SeedUser u : USERS) {
                user.setString(1, u.id());
                user.setString(2, u.email());
                user.setString(3, hash);
                user.setString(4, u.fullName());
                user.executeUpdate();
                role.setString(1, u.id());
                role.setString(2, u.role());
                role.executeUpdate();
            }
        }
    }

    record SeedUser(String id, String email, String fullName, String role) {
    }
}
