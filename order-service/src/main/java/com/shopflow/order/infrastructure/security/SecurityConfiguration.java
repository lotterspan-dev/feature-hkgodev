package com.shopflow.order.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import com.shopflow.common.security.JwtSupport;
import com.shopflow.common.web.servlet.SecurityProblemHandlers;

/** Resource server JWT (9.1, 9.2) dùng cấu hình chung ở shop-common (T11.1). */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, MessageSource messages) throws Exception {
        var problems = new SecurityProblemHandlers(messages);
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/orders/*/ship").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/orders", "/orders/*/pay").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/orders").hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .oauth2ResourceServer(o -> o.authenticationEntryPoint(problems)
                        .jwt(j -> j.jwtAuthenticationConverter(JwtSupport.rolesConverter())));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${jwt.jwks-uri}") String jwksUri, @Value("${jwt.issuer}") String issuer) {
        return JwtSupport.servletDecoder(jwksUri, issuer);
    }
}
