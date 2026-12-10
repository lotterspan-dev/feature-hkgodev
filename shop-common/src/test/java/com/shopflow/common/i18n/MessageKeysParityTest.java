package com.shopflow.common.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** T17.1, NFR-09: mọi service có cùng tập khóa ở bản mặc định, vi và en (thiếu khóa = lộ tên khóa ra UI). */
class MessageKeysParityTest {

    @ParameterizedTest
    @ValueSource(strings = {"identity-service", "catalog-service", "inventory-service", "order-service"})
    void viAndEnHaveTheSameKeys(String service) throws IOException {
        Path dir = Path.of("..", service, "src", "main", "resources");
        Set<String> vi = keys(dir.resolve("messages_vi.properties"));
        assertThat(keys(dir.resolve("messages_en.properties"))).as(service + " en").isEqualTo(vi);
        assertThat(keys(dir.resolve("messages.properties"))).as(service + " default").isEqualTo(vi);
        assertThat(vi).as(service).contains("error.VALIDATION_FAILED", "error.ACCESS_DENIED", "error.NOT_FOUND");
    }

    private static Set<String> keys(Path file) throws IOException {
        var props = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return props.stringPropertyNames();
    }
}
