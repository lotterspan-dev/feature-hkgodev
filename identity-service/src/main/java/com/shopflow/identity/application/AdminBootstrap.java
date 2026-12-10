package com.shopflow.identity.application;

import java.time.Clock;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.id.UuidV7;
import com.shopflow.identity.domain.PasswordPolicy;
import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Credentials;
import com.shopflow.identity.domain.port.Users;

/**
 * Tạo ADMIN đầu tiên lúc khởi động (FR-17, BR-24, 6.10). Chỉ tạo khi chưa có ADMIN nào và đủ cả email lẫn
 * mật khẩu hợp lệ (cùng {@link PasswordPolicy} với đăng ký). Thiếu hoặc yếu thì ghi một dòng WARN không
 * chứa mật khẩu và bỏ qua; service vẫn chạy.
 */
@Component
public class AdminBootstrap {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final Users users;
    private final Credentials credentials;
    private final Clock clock;
    private final String email;
    private final String password;

    public AdminBootstrap(Users users, Credentials credentials, Clock clock,
            @Value("${bootstrap-admin.email:}") String email, @Value("${bootstrap-admin.password:}") String password) {
        this.users = users;
        this.credentials = credentials;
        this.clock = clock;
        this.email = email;
        this.password = password;
    }

    /**
     * Gọi lúc khởi động (runner ở SecurityConfiguration, để proxy audit bắt được).
     *
     * @return id ADMIN vừa tạo, hoặc null nếu bỏ qua (khi đó không có dòng audit)
     */
    @Transactional
    @Audited(action = "ADMIN_BOOTSTRAP", resourceType = "USER", resourceId = "#result")
    public UUID bootstrap() {
        if (users.anyAdmin()) {
            log.info("Admin bootstrap skipped: an ADMIN already exists");
            return null;
        }
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            log.warn("Admin bootstrap skipped: bootstrap-admin.email or bootstrap-admin.password is not set");
            return null;
        }
        if (!PasswordPolicy.isAcceptable(password)) {
            log.warn("Admin bootstrap skipped: bootstrap-admin.password must be {} to {} characters",
                    PasswordPolicy.MIN_LENGTH, PasswordPolicy.MAX_LENGTH);
            return null;
        }
        String normalized = AuthService.normalizeEmail(email);
        if (users.findByEmail(normalized).isPresent()) {
            log.warn("Admin bootstrap skipped: the configured email already belongs to a non-admin account");
            return null;
        }
        var admin = new User(UuidV7.generate(clock), normalized, credentials.hash(password), "Administrator", true,
                Set.of(Role.ADMIN), clock.instant());
        users.insert(admin);
        log.info("Admin bootstrap created the first ADMIN id={}", admin.id());
        return admin.id();
    }
}
