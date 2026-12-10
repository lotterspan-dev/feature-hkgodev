package com.shopflow.order.infrastructure.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.shopflow.order.domain.Payment;
import com.shopflow.order.domain.port.Payments;

/** Bảng payments (chỉ thêm). Cột sinh approved_order_id do DB tính, entity không map. */
@Repository
public class JpaPayments implements Payments {

    private final EntityManager em;

    public JpaPayments(EntityManager em) {
        this.em = em;
    }

    @Override
    public void insert(Payment p) {
        em.persist(new PaymentEntity(p));
        em.flush();   // UNIQUE approved_order_id / transaction_id lộ ra ngay trong transaction này
    }

    @Override
    public List<Payment> findByOrder(UUID orderId) {
        return em.createQuery("select p from PaymentEntity p where p.orderId = :id order by p.createdAt, p.id",
                PaymentEntity.class).setParameter("id", orderId).getResultList().stream()
                .map(PaymentEntity::toDomain).toList();
    }
}
