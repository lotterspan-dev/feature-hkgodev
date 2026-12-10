package com.shopflow.inventory.infrastructure.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Đồng hồ tiêm vào (CLAUDE.md): test thay bằng đồng hồ cố định, không Thread.sleep. */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(com.shopflow.common.audit.AuditConfiguration.class)
public class ClockConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
