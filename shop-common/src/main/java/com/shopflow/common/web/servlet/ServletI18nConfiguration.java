package com.shopflow.common.web.servlet;

import java.util.List;
import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

/**
 * Ngôn ngữ theo {@code Accept-Language}, chỉ vi và en; thiếu header hoặc giá trị lạ thì dùng vi
 * (Detail Design 6.6, 6.9). Không theo locale của máy chủ. Kèm filter correlation id và Content-Language.
 */
@Configuration(proxyBeanMethods = false)
public class ServletI18nConfiguration {

    public static final Locale VI = Locale.of("vi");

    @Bean
    public LocaleResolver localeResolver() {
        var resolver = new AcceptHeaderLocaleResolver();
        resolver.setSupportedLocales(List.of(VI, Locale.ENGLISH));
        resolver.setDefaultLocale(VI);
        return resolver;
    }

    @Bean
    public CorrelationFilter shopflowCorrelationFilter(LocaleResolver localeResolver) {
        return new CorrelationFilter(localeResolver);
    }
}
