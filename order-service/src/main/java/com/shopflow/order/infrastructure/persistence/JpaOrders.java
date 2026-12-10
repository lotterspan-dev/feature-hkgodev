package com.shopflow.order.infrastructure.persistence;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;

import org.hibernate.StaleStateException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.OrderStatus;
import com.shopflow.order.domain.OrderStatusChanged;
import com.shopflow.order.domain.PageResult;
import com.shopflow.order.domain.port.Orders;

/**
 * Cài đặt {@link Orders} bằng JPA. Đọc một trang đơn tốn đúng 2 câu dữ liệu (đơn, rồi mọi dòng của các
 * đơn đó bằng IN) cộng câu đếm; câu đếm được bỏ khi trang đầu chưa đầy (P3).
 */
@Repository
public class JpaOrders implements Orders {

    private static final String UNIQUE_IDEMPOTENCY = "uk_orders_customer_idempotency";

    private final EntityManager em;
    private final Clock clock;

    public JpaOrders(EntityManager em, Clock clock) {
        this.em = em;
        this.clock = clock;
    }

    @Override
    public Optional<Order> find(UUID orderId) {
        return Optional.ofNullable(em.find(OrderEntity.class, orderId)).map(this::withItems);
    }

    @Override
    public Optional<Order> lock(UUID orderId) {
        return Optional.ofNullable(em.find(OrderEntity.class, orderId, LockModeType.PESSIMISTIC_WRITE))
                .map(this::withItems);
    }

    @Override
    public Optional<Order> findByIdempotencyKey(UUID customerId, UUID idempotencyKey) {
        return em.createQuery("""
                select o from OrderEntity o where o.customerId = :customerId and o.idempotencyKey = :key""",
                OrderEntity.class)
                .setParameter("customerId", customerId)
                .setParameter("key", idempotencyKey)
                .getResultList().stream().findFirst().map(this::withItems);
    }

    @Override
    public void insert(Order order) {
        em.persist(OrderEntity.from(order));
        order.items().forEach(i -> em.persist(OrderItemEntity.from(order.id(), i)));
        try {
            em.flush();   // lộ vi phạm UNIQUE (customer_id, idempotency_key) ngay tại đây
        } catch (PersistenceException e) {
            if (violates(e, UNIQUE_IDEMPOTENCY)) {
                throw new DuplicateOrderException(e);
            }
            throw e;
        }
    }

    @Override
    public void update(Order order) {
        OrderEntity entity = em.find(OrderEntity.class, order.id());
        if (entity == null || entity.getVersion() != order.version()) {
            throw versionConflict(order, null);
        }
        entity.applyState(order);
        try {
            em.flush();
        } catch (OptimisticLockException | StaleStateException e) {
            throw versionConflict(order, e);
        }
    }

    @Override
    public void appendHistory(OrderStatusChanged change) {
        em.persist(new OrderStatusHistoryEntity(UuidV7.generate(clock), change.order().id(),
                change.from() == null ? null : change.from().name(), change.to().name(), change.note(),
                change.at()));
    }

    @Override
    public PageResult<Order> findByCustomer(UUID customerId, int page, int size) {
        List<OrderEntity> rows = em.createQuery("""
                select o from OrderEntity o where o.customerId = :customerId
                order by o.createdAt desc, o.id desc""", OrderEntity.class)
                .setParameter("customerId", customerId)
                .setFirstResult(page * size).setMaxResults(size)
                .getResultList();
        long total = total(page, size, rows.size(), () -> em.createQuery(
                "select count(o) from OrderEntity o where o.customerId = :customerId", Long.class)
                .setParameter("customerId", customerId).getSingleResult());
        return new PageResult<>(withItems(rows), page, size, total);
    }

    @Override
    public PageResult<Order> findAll(OrderStatus status, int page, int size) {
        String where = status == null ? "" : " where o.status = :status";
        var query = em.createQuery("select o from OrderEntity o" + where + " order by o.createdAt desc, o.id desc",
                OrderEntity.class);
        var count = em.createQuery("select count(o) from OrderEntity o" + where, Long.class);
        if (status != null) {
            query.setParameter("status", status.name());
            count.setParameter("status", status.name());
        }
        List<OrderEntity> rows = query.setFirstResult(page * size).setMaxResults(size).getResultList();
        long total = total(page, size, rows.size(), count::getSingleResult);
        return new PageResult<>(withItems(rows), page, size, total);
    }

    private Order withItems(OrderEntity entity) {
        return withItems(List.of(entity)).getFirst();
    }

    /** Một câu {@code IN} cho mọi dòng của các đơn trong trang, rồi ghép lại theo thứ tự trang. */
    private List<Order> withItems(List<OrderEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<OrderItem>> items = em.createQuery("""
                select i from OrderItemEntity i where i.orderId in :ids""", OrderItemEntity.class)
                .setParameter("ids", rows.stream().map(OrderEntity::getId).toList())
                .getResultList().stream()
                .collect(Collectors.groupingBy(OrderItemEntity::getOrderId,
                        Collectors.mapping(OrderItemEntity::toDomain, Collectors.toList())));
        return rows.stream().map(r -> r.toDomain(items.getOrDefault(r.getId(), List.of()))).toList();
    }

    /** Trang đầu chưa đầy thì tổng chính là số dòng đã đọc, khỏi chạy câu đếm. */
    private static long total(int page, int size, int read, java.util.function.LongSupplier count) {
        return page == 0 && read < size ? read : count.getAsLong();
    }

    private static DomainException versionConflict(Order order, Exception cause) {
        var e = new DomainException(ErrorCode.VERSION_CONFLICT,
                "Order " + order.id() + " changed since version " + order.version());
        if (cause != null) {
            e.initCause(cause);
        }
        return e;
    }

    private static boolean violates(Throwable e, String constraint) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null
                    && cve.getConstraintName().contains(constraint)) {
                return true;
            }
            if (t.getMessage() != null && t.getMessage().contains(constraint)) {
                return true;
            }
        }
        return false;
    }
}
