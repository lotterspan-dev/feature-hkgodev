package com.shopflow.identity.api;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.shopflow.common.security.JwtSupport;
import com.shopflow.identity.application.AuthService;
import com.shopflow.identity.application.RoleService;
import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;

/** API identity (6.1). Không log body đăng nhập hay mật khẩu. */
@RestController
public class AuthController {

    private final AuthService auth;
    private final RoleService roles;
    private final Map<String, Object> jwks;

    public AuthController(AuthService auth, RoleService roles, RSAKey key) {
        this.auth = auth;
        this.roles = roles;
        this.jwks = new JWKSet(key.toPublicJWK()).toJSONObject();
    }

    public record RegisterRequest(
            @NotBlank(message = "{validation.email.required}") @Email(message = "{validation.email.format}")
            @Size(max = 254, message = "{validation.email.format}") String email,
            @NotBlank(message = "{validation.password.size}") @Size(min = 8, max = 72, message = "{validation.password.size}")
            String password,
            @NotBlank(message = "{validation.fullName.required}") @Size(max = 100, message = "{validation.fullName.size}")
            String fullName) {

        /** Không để mật khẩu lọt vào log qua toString của record. */
        @Override
        public String toString() {
            return "RegisterRequest[email=***]";
        }
    }

    public record LoginRequest(@NotBlank(message = "{validation.email.required}") String email,
            @NotBlank(message = "{validation.password.size}") String password) {
        @Override
        public String toString() {
            return "LoginRequest[***]";
        }
    }

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
    }

    public record UserResponse(UUID id, String email, String fullName, Set<Role> roles) {
        static UserResponse of(User u) {
            return new UserResponse(u.id(), u.email(), u.fullName(), u.roles());
        }
    }

    public record RolesRequest(@NotEmpty(message = "{validation.roles.required}") Set<Role> roles) {
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return UserResponse.of(auth.register(request.email(), request.password(), request.fullName()));
    }

    @PostMapping("/auth/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        var token = auth.login(request.email(), request.password());
        return new TokenResponse(token.accessToken(), "Bearer", token.expiresInSeconds());
    }

    @GetMapping("/auth/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return UserResponse.of(auth.me(JwtSupport.userId(jwt)));
    }

    @PutMapping("/users/{id}/roles")
    public UserResponse setRoles(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody RolesRequest request) {
        return UserResponse.of(roles.setRoles(id, request.roles(), JwtSupport.userId(jwt)));
    }

    /** Public key để các service tự xác minh JWT (7.5). */
    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return jwks;
    }
}
