package com.shopflow.order.domain;

/**
 * Số tiền VND nguyên, không âm (10.4). Phép tính cho ra số âm ném lỗi ngay, nên tổng tiền đơn
 * không bao giờ âm dù có lỗi ở chỗ gọi.
 */
public record Money(long vnd) implements Comparable<Money> {

    public static final Money ZERO = new Money(0);

    public Money {
        if (vnd < 0) {
            throw new IllegalArgumentException("Money must not be negative: " + vnd);
        }
    }

    public static Money of(long vnd) {
        return new Money(vnd);
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(vnd, other.vnd));
    }

    /** @throws IllegalArgumentException khi kết quả âm */
    public Money minus(Money other) {
        return new Money(Math.subtractExact(vnd, other.vnd));
    }

    public Money times(int quantity) {
        return new Money(Math.multiplyExact(vnd, quantity));
    }

    /** {@code percent}% của số tiền, làm tròn xuống (khách không bị giảm quá mức đã công bố). */
    public Money percent(int percent) {
        if (percent < 0 || percent > 100) {
            throw new IllegalArgumentException("percent out of range: " + percent);
        }
        return new Money(Math.multiplyExact(vnd, percent) / 100);
    }

    public Money min(Money other) {
        return vnd <= other.vnd ? this : other;
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(vnd, other.vnd);
    }
}
