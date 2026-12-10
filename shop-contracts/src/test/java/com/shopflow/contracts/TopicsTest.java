package com.shopflow.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Tên topic phải khớp với topic mà deploy/README.md hướng dẫn tạo (Detail Design 14.2).
 */
class TopicsTest {

    @Test
    void mainTopicsMatchDesign() {
        assertThat(Topics.INVENTORY_COMMANDS).isEqualTo("inventory.commands");
        assertThat(Topics.INVENTORY_EVENTS).isEqualTo("inventory.events");
        assertThat(Topics.ORDER_EVENTS).isEqualTo("order.events");
    }

    @Test
    void deadLetterTopicsAppendDltSuffix() {
        assertThat(Topics.INVENTORY_COMMANDS_DLT).isEqualTo(Topics.INVENTORY_COMMANDS + Topics.DLT_SUFFIX);
        assertThat(Topics.INVENTORY_EVENTS_DLT).isEqualTo(Topics.INVENTORY_EVENTS + Topics.DLT_SUFFIX);
        assertThat(Topics.ORDER_EVENTS_DLT).isEqualTo(Topics.ORDER_EVENTS + Topics.DLT_SUFFIX);
        assertThat(Topics.DLT_SUFFIX).isEqualTo(".DLT");
    }
}
