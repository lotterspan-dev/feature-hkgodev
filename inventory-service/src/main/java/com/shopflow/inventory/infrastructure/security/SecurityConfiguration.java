package com.shopflow.inventory.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import com.shopflow.common.security.JwtSupport;
import com.shopflow.common.web.servlet.SecurityProblemHandlers;

/**
 * Resource server JWT (9.1, T11.1). Mọi API của inventory là quản trị (nhập kho, điều chỉnh, xem tồn và
 * reservation, 9.2): chỉ ADMIN. Giữ, cam kết, nhả hàng không có API công khai, chỉ qua Kafka.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, MessageSource messages) throws Exception {
        var problems = new SecurityProblemHandlers(messages);
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().hasRole("ADMIN"))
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
