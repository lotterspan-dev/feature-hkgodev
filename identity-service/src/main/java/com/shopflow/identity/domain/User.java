package com.shopflow.identity.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Người dùng (5.1). {@code email} đã chuẩn hóa chữ thường; không bao giờ chứa mật khẩu rõ. */
public record User(UUID id, String email, String passwordHash, String fullName, boolean enabled, Set<Role> roles,
        Instant createdAt) {

    public User {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(passwordHash, "passwordHash");
        roles = Set.copyOf(roles);
    }

    public boolean isAdmin() {
        return roles.contains(Role.ADMIN);
    }

    /** Không in hash mật khẩu ra log. */
    @Override
    public String toString() {
        return "User[id=" + id + ", roles=" + roles + "]";
    }
}
