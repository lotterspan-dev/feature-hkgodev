package com.shopflow.identity.infrastructure.persistence;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Users;

@Repository
public class JpaUsers implements Users {

    private final EntityManager em;
    private final JdbcClient jdbc;
    private final Clock clock;

    public JpaUsers(EntityManager em, JdbcClient jdbc, Clock clock) {
        this.em = em;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Optional<User> findByEmail(String normalizedEmail) {
        return em.createQuery("select u from UserEntity u where u.email = :email", UserEntity.class)
                .setParameter("email", normalizedEmail).getResultList().stream().findFirst().map(UserEntity::toDomain);
    }

    @Override
    public Optional<User> find(UUID id) {
        return Optional.ofNullable(em.find(UserEntity.class, id)).map(UserEntity::toDomain);
    }

    @Override
    public void insert(User user) {
        em.persist(UserEntity.from(user));
        try {
            em.flush();
        } catch (PersistenceException e) {
            if (String.valueOf(e.getMessage()).contains("uk_users_email")
                    || (e.getCause() != null && String.valueOf(e.getCause().getMessage()).contains("uk_users_email"))) {
                throw new DuplicateEmailException(e);
            }
            throw e;
        }
    }

    @Override
    public void replaceRoles(UUID userId, Set<Role> roles) {
        em.find(UserEntity.class, userId).replaceRoles(roles, clock.instant());
        em.flush();
    }

    @Override
    public long lockAndCountAdmins() {
        return jdbc.sql("SELECT user_id FROM user_roles WHERE role = 'ADMIN' FOR UPDATE").query(String.class).list().size();
    }

    @Override
    public boolean anyAdmin() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM user_roles WHERE role = 'ADMIN')").query(Boolean.class).single();
    }
}
