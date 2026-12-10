package com.shopflow.catalog.infrastructure.security;

import java.time.Clock;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.server.i18n.AcceptHeaderLocaleContextResolver;
import org.springframework.web.server.i18n.LocaleContextResolver;

import com.shopflow.common.security.JwtSupport;

/**
 * Bảo mật reactive (9.1, 9.2, T11.1), ngôn ngữ theo Accept-Language (chỉ vi, en; mặc định vi, 6.9) và đồng
 * hồ tiêm vào. GET công khai; mọi thao tác ghi chỉ ADMIN.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebFluxSecurity
public class CatalogConfiguration {

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(a -> a
                        .pathMatchers("/actuator/health/**").permitAll()
                        .pathMatchers(HttpMethod.GET, "/products", "/products/**", "/variants", "/categories",
                                "/stock/stream").permitAll()
                        .anyExchange().hasRole("ADMIN"))
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(JwtSupport.reactiveRolesConverter())))
                .build();
    }

    @Bean
    ReactiveJwtDecoder reactiveJwtDecoder(@Value("${jwt.jwks-uri}") String jwksUri, @Value("${jwt.issuer}") String issuer) {
        return JwtSupport.reactiveDecoder(jwksUri, issuer);
    }

    @Bean
    LocaleContextResolver localeContextResolver() {
        var resolver = new AcceptHeaderLocaleContextResolver();
        resolver.setSupportedLocales(List.of(Locale.forLanguageTag("vi"), Locale.forLanguageTag("en")));
        resolver.setDefaultLocale(Locale.forLanguageTag("vi"));
        return resolver;
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
