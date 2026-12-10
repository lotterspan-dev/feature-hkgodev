package com.shopflow.common.security;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;

import reactor.core.publisher.Mono;

/**
 * Cấu hình resource server dùng chung (9.1, T11.1). Mọi service kiểm chữ ký RS256 bằng JWKS của identity,
 * kiểm {@code exp} và {@code iss}; claim {@code roles} thành {@code ROLE_*}. JWKS tải lười ở request đầu
 * và được cache (Nimbus), nên identity khởi động lại không làm service khác chết (18.3).
 */
public final class JwtSupport {

    public static final String ROLES_CLAIM = "roles";

    private JwtSupport() {
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer) {
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
                new JwtTimestampValidator(Duration.ofSeconds(30)));
    }

    public static NimbusJwtDecoder servletDecoder(String jwksUri, String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    public static NimbusReactiveJwtDecoder reactiveDecoder(String jwksUri, String issuer) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwksUri).build();
        decoder.setJwtValidator(validator(issuer));
        return decoder;
    }

    public static JwtAuthenticationConverter rolesConverter() {
        var authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(ROLES_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    public static Converter<Jwt, Mono<AbstractAuthenticationToken>> reactiveRolesConverter() {
        return new ReactiveJwtAuthenticationConverterAdapter(rolesConverter());
    }

    /** {@code sub} là id người dùng (UUID). */
    public static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    public static boolean isAdmin(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        return roles != null && roles.contains("ADMIN");
    }
}
