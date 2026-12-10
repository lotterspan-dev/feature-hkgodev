package com.shopflow.order.infrastructure.batch;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.database.JdbcPagingItemReader;
import org.springframework.batch.infrastructure.item.database.Order;
import org.springframework.batch.infrastructure.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.order.application.ReportService;
import com.shopflow.order.domain.port.SalesReports;

/**
 * dailySalesJob (11.2, FR-14, BR-11): gộp order_items theo SKU cho các đơn sang PAID trong ngày (giờ Việt Nam)
 * và hiện còn PAID hoặc SHIPPED (đơn hủy sau khi thanh toán bị loại). Bước 1 xóa số cũ của ngày, bước 2 upsert
 * theo (sales_date, sku), nên chạy lại cùng ngày không nhân đôi. Chunk 500; lỗi tạm thời của DB thử lại 3 lần;
 * dòng lỗi dữ liệu bị bỏ qua và ghi log.
 */
@Configuration(value = "dailySalesJobConfiguration", proxyBeanMethods = false)
public class DailySalesJob {

    public static final String NAME = "dailySalesJob";
    static final int CHUNK = 500;

    private static final Logger log = LoggerFactory.getLogger(DailySalesJob.class);

    @Bean
    Job dailySalesJob(JobRepository repository, Step clearDailySalesStep, Step aggregateDailySalesStep) {
        return new JobBuilder(NAME, repository).start(clearDailySalesStep).next(aggregateDailySalesStep).build();
    }

    @Bean
    Step clearDailySalesStep(JobRepository repository, PlatformTransactionManager transactions, JdbcTemplate jdbc) {
        return new StepBuilder("clearDailySalesStep", repository)
                .tasklet((contribution, context) -> {
                    LocalDate date = (LocalDate) context.getStepContext().getJobParameters().get("date");
                    int removed = jdbc.update("DELETE FROM daily_sales WHERE sales_date = ?", date);
                    log.info("{} cleared {} rows for {}", NAME, removed, date);
                    return RepeatStatus.FINISHED;
                }, transactions)
                .build();
    }

    @Bean
    Step aggregateDailySalesStep(JobRepository repository, PlatformTransactionManager transactions,
            JdbcPagingItemReader<SalesReports.DailySales> dailySalesReader, JdbcTemplate jdbc, Clock clock) {
        return new StepBuilder("aggregateDailySalesStep", repository).<SalesReports.DailySales, SalesReports.DailySales>chunk(CHUNK)
                .transactionManager(transactions)
                .reader(dailySalesReader)
                .writer(chunk -> {
                    LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
                    jdbc.batchUpdate("""
                            INSERT INTO daily_sales (sales_date, sku, units, revenue_vnd, updated_at) VALUES (?, ?, ?, ?, ?)
                            ON DUPLICATE KEY UPDATE units = VALUES(units), revenue_vnd = VALUES(revenue_vnd),
                                                    updated_at = VALUES(updated_at)""",
                            chunk.getItems().stream().map(d -> new Object[] {d.salesDate(), d.sku(), d.units(),
                                    d.revenueVnd(), now}).toList());
                })
                .faultTolerant()
                .retry(TransientDataAccessException.class)
                .retryLimit(3)
                .skip(DataIntegrityViolationException.class)
                .skipLimit(100)
                .skipListener(new SkipListener<SalesReports.DailySales, SalesReports.DailySales>() {
                    @Override
                    public void onSkipInWrite(SalesReports.DailySales item, Throwable t) {
                        log.warn("{} skipped {}: {}", NAME, item, t.getMessage());
                    }
                })
                .build();
    }

    /** Ranh giới ngày theo giờ Việt Nam, đổi sang UTC vì cột lưu UTC. */
    @Bean
    @StepScope
    JdbcPagingItemReader<SalesReports.DailySales> dailySalesReader(DataSource dataSource,
            @Value("#{jobParameters['date']}") LocalDate date) throws Exception {
        LocalDateTime start = date.atStartOfDay(ReportService.ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        LocalDateTime end = date.plusDays(1).atStartOfDay(ReportService.ZONE).withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
        return new JdbcPagingItemReaderBuilder<SalesReports.DailySales>()
                .name("dailySalesReader")
                .dataSource(dataSource)
                .selectClause("i.sku AS sku, SUM(i.quantity) AS units, SUM(i.quantity * i.unit_price_vnd) AS revenue")
                .fromClause("order_items i JOIN orders o ON o.id = i.order_id"
                        + " JOIN order_status_history h ON h.order_id = o.id AND h.to_status = 'PAID'")
                .whereClause("o.status IN ('PAID', 'SHIPPED') AND h.created_at >= :start AND h.created_at < :end")
                .groupClause("i.sku")
                .parameterValues(Map.of("start", start, "end", end))
                .sortKeys(Map.of("sku", Order.ASCENDING))
                .pageSize(CHUNK)
                .rowMapper((rs, i) -> new SalesReports.DailySales(date, rs.getString("sku"), rs.getInt("units"),
                        rs.getLong("revenue")))
                .saveState(false)
                .build();
    }

    @Component
    public static class JdbcSalesReports implements SalesReports {

        private final JobOperator jobs;
        private final Job job;
        private final JdbcTemplate jdbc;
        private final Clock clock;

        JdbcSalesReports(JobOperator jobs, Job dailySalesJob, JdbcTemplate jdbc, Clock clock) {
            this.jobs = jobs;
            this.job = dailySalesJob;
            this.jdbc = jdbc;
            this.clock = clock;
        }

        @Override
        public String runDailySales(LocalDate date) {
            boolean ownsCorrelation = MDC.get(CorrelationIds.MDC_KEY) == null;
            if (ownsCorrelation) {
                MDC.put(CorrelationIds.MDC_KEY, CorrelationIds.newId());
            }
            try {
                // runAt làm mỗi lần chạy là một JobInstance mới; job tự idempotent (xóa rồi upsert theo ngày).
                var params = new JobParametersBuilder()
                        .addLocalDate("date", date)
                        .addLocalDateTime("runAt", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                        .toJobParameters();
                return jobs.start(job, params).getStatus().name();
            } catch (Exception e) {
                throw new IllegalStateException(NAME + " failed for " + date, e);
            } finally {
                if (ownsCorrelation) {
                    MDC.remove(CorrelationIds.MDC_KEY);
                }
            }
        }

        @Override
        public List<DailySales> dailySales(LocalDate from, LocalDate to) {
            return jdbc.query("""
                    SELECT sales_date, sku, units, revenue_vnd FROM daily_sales
                    WHERE sales_date BETWEEN ? AND ? ORDER BY sales_date, sku""",
                    (rs, i) -> new DailySales(rs.getObject("sales_date", LocalDate.class), rs.getString("sku"),
                            rs.getInt("units"), rs.getLong("revenue_vnd")), from, to);
        }
    }

    /** 00:10 hằng ngày cho hôm qua; tắt bằng {@code order.daily-sales.enabled=false}. */
    @Component
    @ConditionalOnProperty(name = "order.daily-sales.enabled", havingValue = "true", matchIfMissing = true)
    static class Schedule {

        private final ReportService reports;

        Schedule(ReportService reports) {
            this.reports = reports;
        }

        @Scheduled(cron = "${order.daily-sales.cron:0 10 0 * * *}", zone = "Asia/Ho_Chi_Minh")
        void nightly() {
            try {
                log.info("{} finished with {}", NAME, reports.runDailySales(null));
            } catch (RuntimeException e) {
                log.error("{} failed", NAME, e);
            }
        }
    }
}
