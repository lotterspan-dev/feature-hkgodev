package com.shopflow.catalog.application;

import org.springframework.stereotype.Component;

import com.shopflow.catalog.domain.CatalogModels.StockUpdate;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Phát thay đổi tồn kho tới các client SSE (FR-13, 7.4). Mỗi client chậm chỉ giữ giá trị mới nhất của
 * từng biến thể (backpressure theo variantId), không làm chậm client khác hay luồng Kafka.
 */
@Component
public class StockStream {

    private final Sinks.Many<StockUpdate> sink = Sinks.many().multicast().directBestEffort();

    public void publish(StockUpdate update) {
        sink.tryEmitNext(update);
    }

    public Flux<StockUpdate> updates() {
        return sink.asFlux()
                .groupBy(StockUpdate::variantId)
                .flatMap(Flux::onBackpressureLatest, Integer.MAX_VALUE);
    }
}
