package com.shopflow.common.audit;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;

/**
 * Bộ lọc GET /admin/audit (6.2, FR-15): khoảng {@code [from, to)} tối đa 90 ngày, mặc định 7 ngày gần nhất,
 * mới nhất trước. Dùng chung cho bản servlet và reactive.
 */
public record AuditQuery(Instant from, Instant to, String action, UUID actorId, int page, int size) {

    public static final Duration MAX_RANGE = Duration.ofDays(90);
    public static final Duration DEFAULT_RANGE = Duration.ofDays(7);

    public static AuditQuery of(Instant from, Instant to, String action, UUID actorId, int page, int size, Instant now) {
        Instant end = to == null ? now : to;
        Instant start = from == null ? end.minus(DEFAULT_RANGE) : from;
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Audit range must be positive and at most 90 days",
                    List.of(new DomainException.FieldViolation("from", "validation.audit.range")));
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Bad paging",
                    List.of(new DomainException.FieldViolation("size", "validation.page.size")));
        }
        return new AuditQuery(start, end, action == null || action.isBlank() ? null : action, actorId, page, size);
    }

    /** Câu SQL dùng tham số có tên {@code :from :to :action :actorId :limit :offset}. */
    public String sql() {
        return "SELECT id, occurred_at, actor_id, action, resource_type, resource_id, details, correlation_id"
                + " FROM audit_events WHERE occurred_at >= :from AND occurred_at < :to"
                + (action == null ? "" : " AND action = :action")
                + (actorId == null ? "" : " AND actor_id = :actorId")
                + " ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset";
    }

    public long offset() {
        return (long) page * size;
    }

    public record Entry(UUID id, Instant occurredAt, UUID actorId, String action, String resourceType,
            String resourceId, String details, String correlationId) {
    }

    public record Page(List<Entry> content, int page, int size, boolean hasNext) {
    }
}
