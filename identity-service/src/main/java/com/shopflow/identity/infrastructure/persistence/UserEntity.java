package com.shopflow.identity.infrastructure.persistence;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;

/** Bảng users và user_roles (5.1). */
@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(nullable = false)
    private boolean enabled;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", length = 20)
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserEntity() {
    }

    static UserEntity from(User u) {
        var e = new UserEntity();
        e.id = u.id();
        e.email = u.email();
        e.passwordHash = u.passwordHash();
        e.fullName = u.fullName();
        e.enabled = u.enabled();
        e.roles = new HashSet<>(u.roles());
        e.createdAt = u.createdAt();
        e.updatedAt = u.createdAt();
        return e;
    }

    void replaceRoles(Set<Role> newRoles, Instant now) {
        roles.clear();
        roles.addAll(newRoles);
        updatedAt = now;
    }

    User toDomain() {
        return new User(id, email, passwordHash, fullName, enabled,
                roles.isEmpty() ? Set.of() : EnumSet.copyOf(roles), createdAt);
    }
}
