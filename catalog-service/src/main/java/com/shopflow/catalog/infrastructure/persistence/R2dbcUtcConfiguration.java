package com.shopflow.catalog.infrastructure.persistence;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.r2dbc.spi.ConnectionFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.r2dbc.convert.R2dbcCustomConversions;
import org.springframework.data.r2dbc.dialect.DialectResolver;

/**
 * {@code Instant} ↔ {@code DATETIME(6)} luôn theo UTC (Detail Design 5.8, 14.6).
 *
 * <p>Mặc định Spring Data đổi {@code Instant} sang {@code LocalDateTime} theo múi giờ của JVM,
 * nên máy chạy +07:00 ghi lệch 7 giờ (đọc lại vẫn "khớp" vì lệch đối xứng, nhưng SQL, báo cáo
 * và service khác thấy sai). Hai converter dưới đây cố định UTC, không phụ thuộc máy chạy.
 */
@Configuration(proxyBeanMethods = false)
public class R2dbcUtcConfiguration {

    @Bean
    R2dbcCustomConversions r2dbcCustomConversions(ConnectionFactory connectionFactory) {
        return R2dbcCustomConversions.of(DialectResolver.getDialect(connectionFactory),
                List.of(InstantToUtcLocalDateTime.INSTANCE, UtcLocalDateTimeToInstant.INSTANCE));
    }

    @WritingConverter
    enum InstantToUtcLocalDateTime implements Converter<Instant, LocalDateTime> {
        INSTANCE;

        @Override
        public LocalDateTime convert(Instant source) {
            return LocalDateTime.ofInstant(source, ZoneOffset.UTC);
        }
    }

    @ReadingConverter
    enum UtcLocalDateTimeToInstant implements Converter<LocalDateTime, Instant> {
        INSTANCE;

        @Override
        public Instant convert(LocalDateTime source) {
            return source.toInstant(ZoneOffset.UTC);
        }
    }
}
