package com.shopflow.identity.application;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;
import com.shopflow.identity.domain.PasswordPolicy;
import com.shopflow.identity.domain.Role;
import com.shopflow.identity.domain.User;
import com.shopflow.identity.domain.port.Credentials;
import com.shopflow.identity.domain.port.Credentials.IssuedToken;
import com.shopflow.identity.domain.port.Users;

/**
 * Đăng ký, đăng nhập (FR-01). Sai email và sai mật khẩu trả <b>cùng</b> UNAUTHENTICATED; khi email không
 * tồn tại vẫn chạy một lần so BCrypt để thời gian phản hồi không lộ tài khoản có tồn tại hay không.
 */
@Service
public class AuthService {

    private final Users users;
    private final Credentials credentials;
    private final Clock clock;
    private final String dummyHash;

    public AuthService(Users users, Credentials credentials, Clock clock) {
        this.users = users;
        this.credentials = credentials;
        this.clock = clock;
        this.dummyHash = credentials.hash(UUID.randomUUID().toString());
    }

    static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /** Tạo tài khoản CUSTOMER. @throws DomainException EMAIL_ALREADY_EXISTS (409), VALIDATION_FAILED */
    @Transactional
    public User register(String email, String password, String fullName) {
        requireAcceptable(password);
        String normalized = normalizeEmail(email);
        if (users.findByEmail(normalized).isPresent()) {
            throw emailTaken();
        }
        var user = new User(UuidV7.generate(clock), normalized, credentials.hash(password), fullName.strip(), true,
                Set.of(Role.CUSTOMER), clock.instant());
        try {
            users.insert(user);
        } catch (Users.DuplicateEmailException e) {
            throw emailTaken();
        }
        return user;
    }

    @Transactional(readOnly = true)
    public IssuedToken login(String email, String password) {
        var user = users.findByEmail(normalizeEmail(email));
        if (user.isEmpty()) {
            credentials.matches(password, dummyHash);
            throw badCredentials();
        }
        if (!credentials.matches(password, user.get().passwordHash()) || !user.get().enabled()) {
            throw badCredentials();
        }
        return credentials.issue(user.get());
    }

    @Transactional(readOnly = true)
    public User me(UUID userId) {
        return users.find(userId).orElseThrow(() -> new DomainException(ErrorCode.UNAUTHENTICATED, "User gone"));
    }

    static void requireAcceptable(String password) {
        if (!PasswordPolicy.isAcceptable(password)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Password violates policy",
                    List.of(new FieldViolation("password", "validation.password.size")));
        }
    }

    private static DomainException emailTaken() {
        return new DomainException(ErrorCode.EMAIL_ALREADY_EXISTS, "Email already registered");
    }

    private static DomainException badCredentials() {
        return new DomainException(ErrorCode.UNAUTHENTICATED, "Bad credentials");
    }
}
