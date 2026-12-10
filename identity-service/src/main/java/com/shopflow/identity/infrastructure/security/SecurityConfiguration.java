package com.shopflow.identity.infrastructure.security;

import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.shopflow.common.security.JwtSupport;
import com.shopflow.common.web.servlet.SecurityProblemHandlers;

/**
 * Khóa ký JWT, bộ mã hóa và bảo vệ endpoint của identity (9.1, 9.2). Private key PEM PKCS#8 lấy từ
 * {@code jwt.private-key} (biến SHOPFLOW_JWT_PRIVATE_KEY); không có thì sinh khóa tạm và cảnh báo.
 * Không bao giờ log nội dung khóa.
 */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(com.shopflow.common.audit.AuditConfiguration.class)
public class SecurityConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

    /** Tạo ADMIN đầu tiên lúc khởi động (FR-17); gọi qua proxy để AuditAspect ghi lại. */
    @Bean
    org.springframework.boot.ApplicationRunner adminBootstrapRunner(
            com.shopflow.identity.application.AdminBootstrap bootstrap) {
        return args -> bootstrap.bootstrap();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    RSAKey jwtSigningKey(@Value("${jwt.private-key:}") String pem) throws JOSEException {
        RSAPrivateCrtKey privateKey;
        RSAPublicKey publicKey;
        try {
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            if (pem == null || pem.isBlank()) {
                log.warn("jwt.private-key is not set: using a temporary RSA key; tokens stop working after restart");
                var generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                var pair = generator.generateKeyPair();
                privateKey = (RSAPrivateCrtKey) pair.getPrivate();
                publicKey = (RSAPublicKey) pair.getPublic();
            } else {
                String base64 = pem.replace("\\n", "\n")
                        .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replaceAll("\\s", "");
                privateKey = (RSAPrivateCrtKey) rsa.generatePrivate(
                        new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
                publicKey = (RSAPublicKey) rsa.generatePublic(
                        new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
            }
        } catch (NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException | ClassCastException e) {
            throw new IllegalStateException("jwt.private-key is not a valid PKCS#8 RSA private key", e);
        }
        return new RSAKey.Builder(publicKey).privateKey(privateKey).keyIDFromThumbprint().build();
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    /** identity tự xác minh token của mình bằng public key cục bộ, không gọi JWKS qua mạng. */
    @Bean
    JwtDecoder jwtDecoder(RSAKey key, @Value("${jwt.issuer}") String issuer) throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
        decoder.setJwtValidator(JwtSupport.validator(issuer));
        return decoder;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, MessageSource messages) throws Exception {
        var problems = new SecurityProblemHandlers(messages);
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/.well-known/jwks.json").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login").permitAll()
                        .requestMatchers("/users/**", "/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .oauth2ResourceServer(o -> o.authenticationEntryPoint(problems)
                        .jwt(j -> j.jwtAuthenticationConverter(JwtSupport.rolesConverter())));
        return http.build();
    }
}
