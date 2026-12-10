package com.shopflow.order.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.order.application.ReportService;
import com.shopflow.order.domain.port.SalesReports.DailySales;

/** Báo cáo doanh thu (FR-14, 6.4); {@code /admin/**} chỉ ADMIN. */
@RestController
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @PostMapping("/admin/jobs/daily-sales")
    public Map<String, String> run(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Map.of("status", reports.runDailySales(date));
    }

    @GetMapping("/admin/reports/daily-sales")
    public List<DailySales> dailySales(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.dailySales(from, to);
    }
}
