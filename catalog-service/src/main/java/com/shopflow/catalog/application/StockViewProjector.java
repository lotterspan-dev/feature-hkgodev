package com.shopflow.catalog.application;

import java.time.Clock;

import org.springframework.stereotype.Service;

import com.shopflow.catalog.domain.CatalogModels.StockUpdate;
import com.shopflow.catalog.domain.port.CatalogStore;
import com.shopflow.common.messaging.MessageEnvelopes.Incoming;
import com.shopflow.contracts.inventory.StockLevelChanged;

import reactor.core.publisher.Mono;

/**
 * Chiếu StockLevelChanged vào stock_view (7.4, 8.3). Chỉ áp dụng khi version lớn hơn bản đang lưu, nên sự
 * kiện đến muộn hoặc gửi lại không ghi đè số mới; chỉ thay đổi thật mới được đẩy ra SSE.
 */
@Service
public class StockViewProjector {

    private final CatalogStore store;
    private final StockStream stream;
    private final Clock clock;

    public StockViewProjector(CatalogStore store, StockStream stream, Clock clock) {
        this.store = store;
        this.stream = stream;
        this.clock = clock;
    }

    public Mono<Boolean> apply(Incoming message) {
        if (!StockLevelChanged.TYPE.equals(message.type())) {
            return Mono.just(false);
        }
        var event = message.payload(StockLevelChanged.class);
        int available = Math.max(0, event.available());
        return store.applyStockLevel(message.messageId(), event.variantId(), available, event.version(), clock.instant())
                .doOnNext(changed -> {
                    if (changed) {
                        stream.publish(new StockUpdate(event.variantId(), available));
                    }
                });
    }
}
