package com.shopflow.identity.domain.port;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;

public interface Users {

    Optional<User> findByEmail(String normalizedEmail);

    Optional<User> find(UUID id);

    /** @throws DuplicateEmailException email đã có (UNIQUE, không phân biệt hoa thường) */
    void insert(User user);

    void replaceRoles(UUID userId, Set<Role> roles);

    /** Khóa mọi dòng ADMIN tới hết transaction rồi đếm, để hai lần gỡ quyền song song không cùng lọt (BR-23). */
    long lockAndCountAdmins();

    boolean anyAdmin();

    final class DuplicateEmailException extends RuntimeException {
        public DuplicateEmailException(Throwable cause) {
            super("Email already registered", cause);
        }
    }
}
