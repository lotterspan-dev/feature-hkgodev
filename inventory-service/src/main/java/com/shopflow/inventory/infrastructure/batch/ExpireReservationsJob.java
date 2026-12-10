package com.shopflow.inventory.infrastructure.batch;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.database.JdbcPagingItemReader;
import org.springframework.batch.infrastructure.item.database.Order;
import org.springframework.batch.infrastructure.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.inventory.application.ReservationService;
import com.shopflow.inventory.domain.ReleaseReason;

/**
 * expireReservationsJob (11.2, FR-10, 7.3): mỗi phút nhả các reservation ACTIVE đã quá hạn, chunk 100.
 *
 * <p>Reader phân trang theo khóa ({@code id > last}), nên dòng vừa nhả rời khỏi tập kết quả không làm lệch trang.
 * Writer gọi {@link ReservationService#release} cho từng đơn: mỗi đơn một transaction riêng có khóa dòng và
 * retry deadlock; chỉ reservation còn ACTIVE bị nhả (COMMITTED trả NotExpirable), nên chạy lại hay chạy đua với
 * CommitReservation thì đúng một bên thắng. Vì vậy chunk dùng ResourcelessTransactionManager: không bọc các
 * transaction đó trong một transaction lớn.
 */
@Configuration(value = "expireReservationsJobConfiguration", proxyBeanMethods = false)
public class ExpireReservationsJob {

    public static final String NAME = "expireReservationsJob";
    static final int CHUNK = 100;

    private static final Logger log = LoggerFactory.getLogger(ExpireReservationsJob.class);

    @Bean
    Job expireReservationsJob(JobRepository repository, Step expireReservationsStep) {
        return new JobBuilder(NAME, repository).start(expireReservationsStep).build();
    }

    @Bean
    Step expireReservationsStep(JobRepository repository, JdbcPagingItemReader<UUID> expiredReservationReader,
            ReservationService reservations) {
        return new StepBuilder("expireReservationsStep", repository).<UUID, UUID>chunk(CHUNK)
                .transactionManager(new ResourcelessTransactionManager())
                .reader(expiredReservationReader)
                .writer(chunk -> {
                    for (UUID orderId : chunk) {
                        var result = reservations.release(orderId, ReleaseReason.RESERVATION_EXPIRED);
                        log.info("expire order={} result={}", orderId, result.getClass().getSimpleName());
                    }
                })
                .faultTolerant()
                .skip(IllegalStateException.class)
                .skipLimit(CHUNK)
                .build();
    }

    @Bean
    @StepScope
    JdbcPagingItemReader<UUID> expiredReservationReader(DataSource dataSource,
            @Value("#{jobParameters['now']}") LocalDateTime now) throws Exception {
        return new JdbcPagingItemReaderBuilder<UUID>()
                .name("expiredReservationReader")
                .dataSource(dataSource)
                .selectClause("id, order_id")
                .fromClause("reservations")
                .whereClause("status = 'ACTIVE' AND expires_at < :now")
                .parameterValues(Map.of("now", now))
                .sortKeys(Map.of("id", Order.ASCENDING))
                .pageSize(CHUNK)
                .rowMapper((rs, i) -> UUID.fromString(rs.getString("order_id")))
                .saveState(false)
                .build();
    }

    /** Lịch chạy; tắt bằng {@code inventory.expire.enabled=false} (test tự gọi {@link #run}). */
    @Component
    @ConditionalOnProperty(name = "inventory.expire.enabled", havingValue = "true", matchIfMissing = true)
    static class Schedule {

        private final Launcher launcher;

        Schedule(Launcher launcher) {
            this.launcher = launcher;
        }

        @Scheduled(fixedDelayString = "${inventory.expire.interval:60s}", initialDelayString = "${inventory.expire.interval:60s}")
        void tick() {
            try {
                launcher.run();
            } catch (Exception e) {
                log.error("{} failed", NAME, e);
            }
        }
    }

    @Component
    public static class Launcher {

        private final JobOperator jobs;
        private final Job job;
        private final Clock clock;

        Launcher(JobOperator jobs, Job expireReservationsJob, Clock clock) {
            this.jobs = jobs;
            this.job = expireReservationsJob;
            this.clock = clock;
        }

        /** Mỗi lần chạy là một JobInstance mới (tham số {@code run}); job tự idempotent. */
        public org.springframework.batch.core.job.JobExecution run() throws Exception {
            org.slf4j.MDC.put(CorrelationIds.MDC_KEY, CorrelationIds.newId());
            try {
                var params = new JobParametersBuilder()
                        .addLocalDateTime("now", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                        .addString("run", UUID.randomUUID().toString())
                        .toJobParameters();
                return jobs.start(job, params);
            } finally {
                org.slf4j.MDC.remove(CorrelationIds.MDC_KEY);
            }
        }
    }
}
