package com.shopflow.identity.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.jwk.RSAKey;
import com.shopflow.common.security.JwtSupport;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Credentials;

/** BCrypt cost 10 và JWT RS256 (claim sub, roles, iss, iat, exp; header kid = thumbprint khóa, 7.5). */
@Component
public class JwtCredentials implements Credentials {

    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(10);
    private final JwtEncoder encoder;
    private final String keyId;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    public JwtCredentials(JwtEncoder encoder, RSAKey key, @Value("${jwt.issuer}") String issuer,
            @Value("${jwt.ttl:30m}") Duration ttl, Clock clock) {
        this.encoder = encoder;
        this.keyId = key.getKeyID();
        this.issuer = issuer;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public String hash(String rawPassword) {
        return passwords.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String hash) {
        return rawPassword != null && passwords.matches(rawPassword, hash);
    }

    @Override
    public IssuedToken issue(User user) {
        Instant now = clock.instant();
        var claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.id().toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(JwtSupport.ROLES_CLAIM, user.roles().stream().map(Enum::name).sorted().toList())
                .build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyId).build();
        return new IssuedToken(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(),
                ttl.toSeconds());
    }
}
