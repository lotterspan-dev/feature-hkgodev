package com.shopflow.order.infrastructure.persistence;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.shopflow.order.domain.port.Promotions;
import com.shopflow.order.domain.pricing.Promotion;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Đọc bảng promotions; {@code params} là JSON số nguyên (5.4). */
@Repository
public class JdbcPromotions implements Promotions {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public JdbcPromotions(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Promotion> find(String code) {
        return jdbc.sql("""
                SELECT code, type, params, active, valid_from, valid_to
                FROM promotions WHERE code = :code COLLATE utf8mb4_bin""")
                .param("code", code)
                .query((rs, n) -> new Promotion(rs.getString("code"), rs.getString("type"),
                        params(rs.getString("params")), rs.getBoolean("active"),
                        utc(rs.getObject("valid_from", LocalDateTime.class)),
                        utc(rs.getObject("valid_to", LocalDateTime.class))))
                .optional();
    }

    private Map<String, Integer> params(String text) {
        JsonNode node = json.readTree(text);
        var map = new HashMap<String, Integer>();
        for (String name : node.propertyNames()) {
            if (node.get(name).canConvertToInt()) {
                map.put(name, node.get(name).asInt());
            }
        }
        return map;
    }

    private static Instant utc(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
