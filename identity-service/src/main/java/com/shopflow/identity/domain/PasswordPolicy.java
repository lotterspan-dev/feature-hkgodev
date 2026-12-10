package com.shopflow.identity.domain;

/**
 * Quy tắc mật khẩu duy nhất cho cả đăng ký và AdminBootstrap (4.1, 6.6, C2): 8 đến 72 ký tự (BCrypt chỉ
 * dùng 72 byte đầu). Đổi mức tối thiểu thì đổi cả Detail Design 4.1 và 6.6.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 72;

    private PasswordPolicy() {
    }

    public static boolean isAcceptable(String password) {
        return password != null && password.length() >= MIN_LENGTH && password.length() <= MAX_LENGTH
                && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= MAX_LENGTH;
    }
}
