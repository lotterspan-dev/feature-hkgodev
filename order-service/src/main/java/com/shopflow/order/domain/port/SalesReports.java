package com.shopflow.order.domain.port;

import java.time.LocalDate;
import java.util.List;

/** Báo cáo doanh thu theo ngày (FR-14, 11.2). Ngày tính theo Asia/Ho_Chi_Minh, theo thời điểm sang PAID (BR-11). */
public interface SalesReports {

    /** Chạy dailySalesJob cho một ngày; chạy lại cùng ngày cho cùng kết quả. @return trạng thái job */
    String runDailySales(LocalDate date);

    List<DailySales> dailySales(LocalDate from, LocalDate to);

    record DailySales(LocalDate salesDate, String sku, int units, long revenueVnd) {
    }
}
