package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;

import com.shopflow.inventory.domain.ReleaseReason;
import com.shopflow.inventory.domain.Reservation;
import com.shopflow.inventory.domain.ReservationStatus;
import com.shopflow.inventory.domain.port.Reservations;

/** {@link Reservations} bằng JPA. Đọc reservation kèm dòng bằng một câu JOIN FETCH (không N+1). */
@Repository
public class JpaReservations implements Reservations {

    private static final String BY_ORDER =
            "select distinct r from ReservationEntity r left join fetch r.lines where r.orderId = :orderId";

    private final EntityManager em;

    public JpaReservations(EntityManager em) {
        this.em = em;
    }

    @Override
    public Optional<Reservation> findByOrderId(UUID orderId) {
        return em.createQuery(BY_ORDER, ReservationEntity.class)
                .setParameter("orderId", orderId)
                .getResultList().stream().findFirst().map(ReservationEntity::toDomain);
    }

    /** SELECT ... FOR UPDATE trên dòng reservation và các dòng con. */
    @Override
    public Optional<Reservation> lockByOrderId(UUID orderId) {
        return em.createQuery(BY_ORDER, ReservationEntity.class)
                .setParameter("orderId", orderId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().map(ReservationEntity::toDomain);
    }

    @Override
    public void insert(Reservation reservation) {
        em.persist(ReservationEntity.from(reservation));
        try {
            em.flush();   // lộ vi phạm UNIQUE order_id ngay tại đây, không phải lúc commit
        } catch (PersistenceException e) {
            if (isDuplicateOrder(e)) {
                throw new DuplicateReservationException(reservation.orderId(), e);
            }
            throw e;
        }
    }

    @Override
    public void updateStatus(UUID reservationId, ReservationStatus status, ReleaseReason releaseReason, Instant now) {
        ReservationEntity entity = em.find(ReservationEntity.class, reservationId);
        entity.changeStatus(status, releaseReason, now);
    }

    private static boolean isDuplicateOrder(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null
                    && cve.getConstraintName().contains("uk_reservations_order")) {
                return true;
            }
            if (t.getMessage() != null && t.getMessage().contains("uk_reservations_order")) {
                return true;
            }
        }
        return false;
    }
}
