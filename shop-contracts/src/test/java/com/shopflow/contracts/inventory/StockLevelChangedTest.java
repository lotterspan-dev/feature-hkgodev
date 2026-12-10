package com.shopflow.contracts.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Hợp đồng StockLevelChanged (Detail Design 14.5). */
class StockLevelChangedTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final StockLevelChanged sample = new StockLevelChanged(
            UUID.fromString("01938000-0000-7000-8003-000000000003"), 15, 3, 12, 7);

    @Test
    void roundTrip() {
        assertThat(mapper.readValue(mapper.writeValueAsString(sample), StockLevelChanged.class)).isEqualTo(sample);
    }

    @Test
    void wireFormatHasExactlyTheFieldsOf14_5() {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(sample));

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("variantId", "onHand", "reserved", "available", "version");
        assertThat(json.get("variantId").asString()).isEqualTo("01938000-0000-7000-8003-000000000003");
    }

    @Test
    void readsVersion1SampleAndIgnoresUnknownFields() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/contracts/v1/StockLevelChanged.json")) {
            assertThat(mapper.readValue(in, StockLevelChanged.class)).isEqualTo(sample);
        }
    }

    @Test
    void typeNameMatchesMessageTable() {
        assertThat(StockLevelChanged.TYPE).isEqualTo("StockLevelChanged");
    }
}
