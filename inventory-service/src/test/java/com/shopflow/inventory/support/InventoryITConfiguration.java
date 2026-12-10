package com.shopflow.inventory.support;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.shopflow.inventory.LocalMariaDbConfiguration;

/** Cấu hình chung cho IT của giữ hàng: MariaDB thật, đồng hồ chỉnh được, helper đọc DB. */
@TestConfiguration(proxyBeanMethods = false)
@Import(LocalMariaDbConfiguration.class)
public class InventoryITConfiguration {

    public static final Instant START = Instant.parse("2026-12-08T03:00:00Z");

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock(START);
    }

    @Bean
    StockProbe stockProbe(JdbcClient jdbc) {
        return new StockProbe(jdbc);
    }
}
