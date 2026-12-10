package com.shopflow.inventory.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * Hàng đang giữ cho một đơn (Detail Design 5.3). Mỗi {@code orderId} tối đa một reservation.
 * {@code releaseReason} có giá trị khi và chỉ khi {@code RELEASED} (giống CHECK ở DB).
 */
public record Reservation(UUID id, UUID orderId, ReservationStatus status, @Nullable ReleaseReason releaseReason,
        Instant expiresAt, Instant createdAt, List<ReservationLine> lines) {

    /** Thứ tự khóa dòng tồn kho: variant_id tăng dần theo dạng chữ (8.1), mọi đường đều dùng chung. */
    public static final Comparator<ReservationLine> LOCK_ORDER =
            Comparator.comparing(line -> line.variantId().toString());

    public Reservation {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(createdAt, "createdAt");
        if ((status == ReservationStatus.RELEASED) != (releaseReason != null)) {
            throw new IllegalArgumentException("releaseReason must be set iff RELEASED: " + status + ", " + releaseReason);
        }
        lines = sortedDistinct(lines);
    }

    /** Dòng giữ hàng theo thứ tự khóa; từ chối danh sách rỗng hoặc trùng biến thể. */
    public static List<ReservationLine> sortedDistinct(List<ReservationLine> lines) {
        Objects.requireNonNull(lines, "lines");
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("A reservation needs at least one line");
        }
        var seen = new HashSet<UUID>();
        for (ReservationLine line : lines) {
            if (!seen.add(line.variantId())) {
                throw new IllegalArgumentException("Duplicate variant in reservation: " + line.variantId());
            }
        }
        return lines.stream().sorted(LOCK_ORDER).toList();
    }
}
