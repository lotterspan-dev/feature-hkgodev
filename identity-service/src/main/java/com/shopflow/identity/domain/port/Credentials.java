package com.shopflow.identity.domain.port;

import com.shopflow.identity.domain.User;

/** Băm mật khẩu (BCrypt cost 10) và cấp access token (JWT RS256, 30 phút). */
public interface Credentials {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String hash);

    IssuedToken issue(User user);

    record IssuedToken(String accessToken, long expiresInSeconds) {
    }
}
