package com.shopflow.order.infrastructure.config;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.port.PaymentGateway;
import com.shopflow.order.domain.port.Promotions;
import com.shopflow.order.domain.pricing.DiscountPolicyFactory;
import com.shopflow.order.infrastructure.payment.FakePaymentGateway;
import com.shopflow.order.infrastructure.payment.LoggingPaymentGateway;

/** Bean ghép domain thuần với hạ tầng: đồng hồ, factory khuyến mãi, cổng thanh toán. */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(com.shopflow.common.audit.AuditConfiguration.class)
public class OrderConfiguration {

    /** Đồng hồ tiêm vào (CLAUDE.md): test thay bằng đồng hồ điều khiển được, không Thread.sleep. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    DiscountPolicyFactory discountPolicyFactory(Promotions promotions) {
        return new DiscountPolicyFactory(promotions, DiscountPolicyFactory.defaultBuilders());
    }

    @Bean
    PaymentGateway paymentGateway(@Value("${payment.fake.limit-vnd:30000000}") long limitVnd) {
        return new LoggingPaymentGateway(new FakePaymentGateway(Money.of(limitVnd)));
    }
}
