package com.shopflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Credentials;
import com.shopflow.identity.domain.port.Users;

/** T10.2: thiếu email, thiếu hoặc yếu mật khẩu thì không tạo; đúng 8 ký tự thì tạo (biên). */
class AdminBootstrapTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "admin@shop.local, NULL,      false",
            "NULL,             12345678,  false",
            "admin@shop.local, 1234567,   false",
            "admin@shop.local, 12345678,  true"})
    void createsOnlyWithEmailAndAcceptablePassword(String email, String password, boolean created) {
        var users = new FakeUsers();
        new AdminBootstrap(users, new PlainCredentials(), Clock.systemUTC(), email, password).bootstrap();
        assertThat(users.saved).hasSize(created ? 1 : 0);
        if (created) {
            assertThat(users.saved.getFirst().roles()).containsExactly(Role.ADMIN);
            assertThat(users.saved.getFirst().passwordHash()).isNotEqualTo(password);
        }
    }

    static final class FakeUsers implements Users {
        final List<User> saved = new ArrayList<>();

        public Optional<User> findByEmail(String email) {
            return saved.stream().filter(u -> u.email().equals(email)).findFirst();
        }

        public Optional<User> find(UUID id) {
            return Optional.empty();
        }

        public void insert(User user) {
            saved.add(user);
        }

        public void replaceRoles(UUID userId, Set<Role> roles) {
        }

        public long lockAndCountAdmins() {
            return saved.stream().filter(User::isAdmin).count();
        }

        public boolean anyAdmin() {
            return lockAndCountAdmins() > 0;
        }
    }

    static final class PlainCredentials implements Credentials {
        public String hash(String raw) {
            return "hashed:" + raw.length();
        }

        public boolean matches(String raw, String hash) {
            return false;
        }

        public IssuedToken issue(User user) {
            return new IssuedToken("t", 1);
        }
    }
}
