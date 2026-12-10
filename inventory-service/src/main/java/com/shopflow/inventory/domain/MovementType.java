package com.shopflow.inventory.domain;

/**
 * Loại dòng {@code stock_movements} (Detail Design 5.3, 5.8).
 *
 * <p>Ý nghĩa {@code quantity} (5.8 "số thay đổi; ADJUST có thể âm"):
 * <ul>
 *   <li>RECEIPT: số nhập, dương, cộng vào on_hand.</li>
 *   <li>RESERVE / RELEASE: số giữ / nhả, dương, cộng / trừ reserved; on_hand không đổi.</li>
 *   <li>COMMIT: số đã bán, dương, trừ cả on_hand và reserved.</li>
 *   <li>ADJUST: chênh lệch on_hand, có dấu (điều chỉnh tay, hoặc trả lại hàng khi hủy đơn đã thanh toán).</li>
 * </ul>
 * Vì vậy on_hand = Σ RECEIPT + Σ ADJUST − Σ COMMIT và reserved = Σ RESERVE − Σ RELEASE − Σ COMMIT.
 */
public enum MovementType {
    RECEIPT,
    RESERVE,
    RELEASE,
    COMMIT,
    ADJUST
}
