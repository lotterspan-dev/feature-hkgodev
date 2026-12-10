package com.shopflow.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.shopflow.contracts.inventory.ReservationCommands.ReserveStock;

/** T07.4, 14.5: consumer bỏ qua trường lạ ở cả phong bì lẫn payload; ghi rồi đọc lại giữ nguyên. */
class MessageEnvelopesTest {

    @Test
    void readsV1WithUnknownFieldsAndRoundTrips() {
        UUID id = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID variant = UUID.randomUUID();
        String v1 = """
                {"messageId":"%s","type":"ReserveStock","occurredAt":"2026-12-08T03:00:00Z","correlationId":"c-1",
                 "schemaHint":"future","payload":{"orderId":"%s","lines":[{"variantId":"%s","quantity":2,"note":"x"}],
                 "ttlSeconds":900,"priority":"HIGH"}}""".formatted(id, order, variant);

        var message = MessageEnvelopes.read(v1);
        var command = message.payload(ReserveStock.class);
        assertThat(message.messageId()).isEqualTo(id);
        assertThat(message.occurredAt()).isEqualTo(Instant.parse("2026-12-08T03:00:00Z"));
        assertThat(command.lines()).singleElement().satisfies(l -> assertThat(l.quantity()).isEqualTo(2));
        assertThat(command.ttlSeconds()).isEqualTo(900);

        String written = MessageEnvelopes.write(id, "ReserveStock", message.occurredAt(), "c-1",
                "{\"orderId\":\"" + order + "\",\"lines\":[],\"ttlSeconds\":60}");
        assertThat(MessageEnvelopes.read(written).payload(ReserveStock.class).orderId()).isEqualTo(order);
    }
}
