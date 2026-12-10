package com.shopflow.inventory.domain;

import java.util.List;

/** Kết quả giữ hàng (Detail Design 7.1 pha 2). Handler Kafka (T07.3) đổi thành sự kiện tương ứng. */
public sealed interface ReserveResult {

    /** Giữ đủ mọi dòng → StockReserved. */
    record Reserved(Reservation reservation) implements ReserveResult {
    }

    /** Đơn này đã có reservation (lệnh gửi lại, 8.3): không giữ thêm; trả reservation cũ. */
    record AlreadyReserved(Reservation reservation) implements ReserveResult {
    }

    /** Thiếu hàng ở ít nhất một dòng: không dòng nào được giữ → StockReservationFailed. */
    record Rejected(List<Shortage> shortages) implements ReserveResult {
        public Rejected {
            shortages = List.copyOf(shortages);
        }
    }
}
