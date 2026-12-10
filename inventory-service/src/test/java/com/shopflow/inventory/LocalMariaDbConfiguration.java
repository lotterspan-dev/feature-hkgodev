package com.shopflow.inventory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * MariaDB thật cho test (CLAUDE.md: không dùng H2), cài sẵn trên máy, không dùng Docker.
 * Mỗi Spring context tạo một schema riêng {@code inventory_it_<ngẫu nhiên>} và xóa khi JVM thoát,
 * nên các test không dẫm lên dữ liệu của nhau hay của service đang chạy.
 *
 * <p>Máy chủ, tài khoản và mật khẩu lấy từ cấu hình {@code spring.datasource.*} của service
 * (ghi đè ở {@code application-local.yml}, không commit). Tài khoản cần quyền tạo và xóa database.
 */
@TestConfiguration(proxyBeanMethods = false)
public class LocalMariaDbConfiguration {

    private static final Pattern HOST_PORT = Pattern.compile("jdbc:mariadb://([^/]+)/");

    @Bean
    DynamicPropertyRegistrar localMariaDb(Environment env) {
        String url = env.getRequiredProperty("spring.datasource.url");
        Matcher m = HOST_PORT.matcher(url);
        if (!m.find()) {
            throw new IllegalStateException("Unsupported JDBC URL: " + url);
        }
        String hostPort = m.group(1);
        String user = env.getRequiredProperty("spring.datasource.username");
        String password = env.getProperty("spring.datasource.password", "");

        String schema = "inventory_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        execute(hostPort, user, password, "CREATE DATABASE `" + schema + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_uca1400_ai_ci");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                execute(hostPort, user, password, "DROP DATABASE IF EXISTS `" + schema + "`");
            } catch (RuntimeException ignored) {
                // MariaDB đã tắt trước JVM: không còn gì để dọn.
            }
        }));
        String jdbcUrl = "jdbc:mariadb://" + hostPort + "/" + schema;
        return registry -> {
            registry.add("spring.datasource.url", () -> jdbcUrl);
            registry.add("spring.datasource.username", () -> user);
            registry.add("spring.datasource.password", () -> password);
            registry.add("spring.datasource.hikari.transaction-isolation", () -> "TRANSACTION_READ_COMMITTED");
        };
    }

    private static void execute(String hostPort, String user, String password, String sql) {
        try (Connection c = DriverManager.getConnection("jdbc:mariadb://" + hostPort + "/", user, password);
                Statement s = c.createStatement()) {
            s.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot reach MariaDB at " + hostPort
                    + " (kiểm application-local.yml của service)", e);
        }
    }
}
