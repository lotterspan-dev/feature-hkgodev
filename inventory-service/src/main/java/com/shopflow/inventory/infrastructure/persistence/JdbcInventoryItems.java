package com.shopflow.inventory.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;

import org.hibernate.StaleStateException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.inventory.domain.InventoryItem;
import com.shopflow.inventory.domain.port.InventoryItems;

/**
 * {@link InventoryItems} trên MariaDB. Thay đổi số lượng là một câu UPDATE có điều kiện, nguyên tử ở DB,
 * không đọc trước (8.1); điều kiện trong WHERE cùng với CHECK của bảng giữ bất biến
 * {@code 0 <= reserved <= on_hand}. Chỉ {@link #adjust} đi qua entity để dùng {@code @Version}.
 *
 * <p>JdbcClient và EntityManager dùng chung connection và transaction (JpaTransactionManager).
 */
@Repository
public class JdbcInventoryItems implements InventoryItems {

    static final RowMapper<InventoryItem> ROW = (rs, n) -> new InventoryItem(
            UUID.fromString(rs.getString("variant_id")), rs.getString("sku"),
            rs.getInt("on_hand"), rs.getInt("reserved"), rs.getLong("version"));

    private final JdbcClient jdbc;
    private final EntityManager em;

    public JdbcInventoryItems(JdbcClient jdbc, EntityManager em) {
        this.jdbc = jdbc;
        this.em = em;
    }

    @Override
    public Optional<InventoryItem> find(UUID variantId) {
        return jdbc.sql("SELECT variant_id, sku, on_hand, reserved, version FROM inventory_items WHERE variant_id = :id")
                .param("id", Sql.uuid(variantId))
                .query(ROW).optional();
    }

    @Override
    public List<InventoryItem> findAll(Collection<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT variant_id, sku, on_hand, reserved, version FROM inventory_items WHERE variant_id IN (:ids)")
                .param("ids", variantIds.stream().map(Sql::uuid).toList())
                .query(ROW).list();
    }

    /** Một câu upsert: hai lần nhập kho đồng thời cho biến thể mới không tạo hai dòng, không mất số. */
    @Override
    public InventoryItem receive(UUID variantId, String sku, int quantity, Instant now) {
        jdbc.sql("""
                INSERT INTO inventory_items (variant_id, sku, on_hand, reserved, version, created_at, updated_at)
                VALUES (:id, :sku, :qty, 0, 0, :now, :now)
                ON DUPLICATE KEY UPDATE on_hand = on_hand + VALUES(on_hand), version = version + 1,
                                        updated_at = VALUES(updated_at)""")
                .param("id", Sql.uuid(variantId)).param("sku", sku).param("qty", quantity).param("now", Sql.utc(now))
                .update();
        return find(variantId).orElseThrow();
    }

    @Override
    public InventoryItem adjust(UUID variantId, long expectedVersion, int newOnHand, Instant now) {
        InventoryItemEntity entity = em.find(InventoryItemEntity.class, variantId);
        if (entity == null) {
            throw new DomainException(ErrorCode.NOT_FOUND, "No inventory item " + variantId);
        }
        if (entity.getVersion() != expectedVersion) {
            throw versionConflict(variantId, expectedVersion, null);
        }
        entity.changeOnHand(newOnHand, now);
        try {
            em.flush();   // UPDATE ... WHERE version = ?: 0 dòng nếu có người sửa xen giữa
        } catch (OptimisticLockException | StaleStateException e) {
            throw versionConflict(variantId, expectedVersion, e);
        }
        return entity.toDomain();
    }

    @Override
    public boolean commit(UUID variantId, int quantity, Instant now) {
        return update("""
                UPDATE inventory_items
                SET on_hand = on_hand - :qty, reserved = reserved - :qty, version = version + 1, updated_at = :now
                WHERE variant_id = :id AND reserved >= :qty""", variantId, quantity, now);
    }

    @Override
    public boolean releaseReserved(UUID variantId, int quantity, Instant now) {
        return update("""
                UPDATE inventory_items
                SET reserved = reserved - :qty, version = version + 1, updated_at = :now
                WHERE variant_id = :id AND reserved >= :qty""", variantId, quantity, now);
    }

    @Override
    public boolean restoreOnHand(UUID variantId, int quantity, Instant now) {
        return update("""
                UPDATE inventory_items
                SET on_hand = on_hand + :qty, version = version + 1, updated_at = :now
                WHERE variant_id = :id""", variantId, quantity, now);
    }

    private boolean update(String sql, UUID variantId, int quantity, Instant now) {
        return jdbc.sql(sql).param("id", Sql.uuid(variantId)).param("qty", quantity).param("now", Sql.utc(now))
                .update() == 1;
    }

    private static DomainException versionConflict(UUID variantId, long expected, Throwable cause) {
        var ex = new DomainException(ErrorCode.VERSION_CONFLICT,
                "Inventory item " + variantId + " changed since version " + expected);
        if (cause != null) {
            ex.initCause(cause);
        }
        return ex;
    }
}
