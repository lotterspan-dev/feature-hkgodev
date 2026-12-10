package com.shopflow.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class CorrelationIdsTest {

    @AfterEach
    void clear() {
        MDC.remove(CorrelationIds.MDC_KEY);
    }

    @Test
    void usesTheValueInMdc() {
        MDC.put(CorrelationIds.MDC_KEY, "corr-42");

        assertThat(CorrelationIds.currentOrNew()).isEqualTo("corr-42");
    }

    @Test
    void generatesWhenMissing() {
        String id = CorrelationIds.currentOrNew();

        assertThat(id).isNotBlank().hasSizeLessThanOrEqualTo(CorrelationIds.MAX_LENGTH);
        assertThat(CorrelationIds.currentOrNew()).isNotEqualTo(id);
    }
}
