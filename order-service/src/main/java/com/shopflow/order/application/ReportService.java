package com.shopflow.order.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.domain.port.SalesReports;

/** Use case báo cáo (FR-14): chạy tay dailySalesJob và đọc daily_sales; mặc định là hôm qua theo giờ Việt Nam. */
@Service
public class ReportService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int MAX_DAYS = 366;

    private final SalesReports reports;
    private final Clock clock;

    public ReportService(SalesReports reports, Clock clock) {
        this.reports = reports;
        this.clock = clock;
    }

    public String runDailySales(LocalDate date) {
        LocalDate day = date == null ? yesterday() : date;
        if (!day.isBefore(LocalDate.now(clock.withZone(ZONE)).plusDays(1))) {
            throw invalid("date");
        }
        return reports.runDailySales(day);
    }

    public List<SalesReports.DailySales> dailySales(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? yesterday() : to;
        LocalDate start = from == null ? end : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw invalid("from");
        }
        return reports.dailySales(start, end);
    }

    LocalDate yesterday() {
        return LocalDate.now(clock.withZone(ZONE)).minusDays(1);
    }

    private static DomainException invalid(String field) {
        return new DomainException(ErrorCode.VALIDATION_FAILED, "Bad report date range",
                List.of(new DomainException.FieldViolation(field, "validation.report.range")));
    }
}
