package com.shopflow.inventory.api;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.shopflow.inventory.application.StockAdminService;

/**
 * API quản trị tồn kho (Detail Design 6.3, FR-05). Quyền ADMIN được áp ở T11 (JWT); trước đó cổng
 * service không có đường vào công khai (B2). Giữ / cam kết / nhả không có API ở đây: chỉ qua Kafka.
 */
@RestController
public class StockAdminController {

    private final StockAdminService service;

    public StockAdminController(StockAdminService service) {
        this.service = service;
    }

    @PostMapping("/inventory/{variantId}/receipts")
    @ResponseStatus(HttpStatus.OK)
    public InventoryResponse receive(@PathVariable UUID variantId, @Valid @RequestBody ReceiptRequest request) {
        return InventoryResponse.from(service.receive(variantId, request.sku(), request.quantity()));
    }

    @PostMapping("/inventory/{variantId}/adjustments")
    public InventoryResponse adjust(@PathVariable UUID variantId, @Valid @RequestBody AdjustmentRequest request) {
        return InventoryResponse.from(
                service.adjust(variantId, request.newOnHand(), request.reason().strip(), request.version()));
    }

    @GetMapping("/inventory/{variantId}")
    public InventoryResponse get(@PathVariable UUID variantId) {
        return InventoryResponse.from(service.get(variantId));
    }

    @GetMapping("/reservations/{orderId}")
    public ReservationResponse reservation(@PathVariable UUID orderId) {
        return ReservationResponse.from(service.reservation(orderId));
    }
}
