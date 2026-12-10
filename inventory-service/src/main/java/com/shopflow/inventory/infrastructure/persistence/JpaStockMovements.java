package com.shopflow.inventory.infrastructure.persistence;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.shopflow.inventory.domain.StockMovement;
import com.shopflow.inventory.domain.port.StockMovements;

@Repository
public class JpaStockMovements implements StockMovements {

    private final EntityManager em;

    public JpaStockMovements(EntityManager em) {
        this.em = em;
    }

    @Override
    public void append(StockMovement movement) {
        em.persist(StockMovementEntity.from(movement));
    }
}
