package com.shopflow.order.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.shopflow.common.audit.Audited;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.DomainException.FieldViolation;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.common.id.UuidV7;
import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.Order;
import com.shopflow.order.domain.OrderItem;
import com.shopflow.order.domain.OrderLine;
import com.shopflow.order.domain.OrderStatusChanged;
import com.shopflow.order.domain.ShippingInfo;
import com.shopflow.order.domain.port.CatalogClient;
import com.shopflow.order.domain.port.CatalogClient.CatalogVariant;
import com.shopflow.order.domain.port.Orders;

/**
 * Tạo đơn PENDING (FR-06, 7.1 pha 1):
 * <ol>
 * <li>Idempotency-Key (BR-13): đã có đơn cùng key thì so {@code request_hash}: giống trả đơn cũ, khác 422.</li>
 * <li>Gọi catalog với ngôn ngữ của khách (6.9), ngoài transaction để không giữ kết nối DB khi chờ mạng.</li>
 * <li>Chụp sku, tên, giá (BR-02, BR-21), tính khuyến mãi, lưu đơn; listener ghi lịch sử và outbox
 * ReserveStock trong cùng transaction.</li>
 * </ol>
 */
@Service
public class CheckoutService {

    private final Orders orders;
    private final CatalogClient catalog;
    private final PricingService pricing;
    private final ApplicationEventPublisher events;
    private final TransactionOperations transactions;
    private final Clock clock;

    public CheckoutService(Orders orders, CatalogClient catalog, PricingService pricing,
            ApplicationEventPublisher events, TransactionOperations transactions, Clock clock) {
        this.orders = orders;
        this.catalog = catalog;
        this.pricing = pricing;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** @param locale {@code vi} hoặc {@code en}, đã chuẩn hóa từ Accept-Language */
    public record PlaceOrder(UUID customerId, UUID idempotencyKey, List<OrderLine> lines, String promoCode,
            ShippingInfo shipping, String locale) {
    }

    /** @param replayed true khi đây là đơn đã tạo trước đó với cùng Idempotency-Key */
    public record Placed(Order order, boolean replayed) {
    }

    @Audited(action = "ORDER_CHECKOUT", resourceType = "ORDER", resourceId = "#result.replayed() ? null : #result.order().id()")
    public Placed place(PlaceOrder cmd) {
        OrderLine.check(cmd.lines());
        String promoCode = normalizePromo(cmd.promoCode());
        String hash = requestHash(cmd.lines(), promoCode, cmd.shipping());

        var existing = orders.findByIdempotencyKey(cmd.customerId(), cmd.idempotencyKey());
        if (existing.isPresent()) {
            return replay(existing.get(), hash);
        }

        List<OrderItem> items = snapshot(cmd.lines(), cmd.locale());
        Instant now = clock.instant();
        Money discount = pricing.discount(items, promoCode, now);
        OrderStatusChanged created = Order.place(UuidV7.generate(clock), cmd.customerId(), items, discount,
                promoCode, cmd.idempotencyKey(), hash, cmd.shipping(), cmd.locale(), now);
        try {
            transactions.executeWithoutResult(status -> {
                orders.insert(created.order());
                events.publishEvent(created);
            });
            return new Placed(created.order(), false);
        } catch (Orders.DuplicateOrderException e) {
            // Hai request cùng key chạy song song: request thua đọc đơn của request thắng.
            return replay(orders.findByIdempotencyKey(cmd.customerId(), cmd.idempotencyKey()).orElseThrow(), hash);
        }
    }

    private static Placed replay(Order existing, String hash) {
        if (!existing.requestHash().equals(hash)) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_CONFLICT,
                    "Idempotency-Key reused with different body for order " + existing.id());
        }
        return new Placed(existing, true);
    }

    /** Biến thể ẩn hoặc không có trong phản hồi catalog → VARIANT_INACTIVE, kèm dòng nào (BR-16, C12). */
    private List<OrderItem> snapshot(List<OrderLine> lines, String locale) {
        Map<UUID, CatalogVariant> variants = catalog.findVariants(
                lines.stream().map(OrderLine::variantId).toList(), locale);
        var items = new ArrayList<OrderItem>(lines.size());
        var inactive = new ArrayList<FieldViolation>();
        for (int i = 0; i < lines.size(); i++) {
            OrderLine line = lines.get(i);
            CatalogVariant v = variants.get(line.variantId());
            if (v == null || !v.active()) {
                inactive.add(new FieldViolation("items[" + i + "].variantId", "validation.variant.inactive"));
            } else {
                items.add(new OrderItem(line.variantId(), v.sku(), v.productName(), line.quantity(), v.price()));
            }
        }
        if (!inactive.isEmpty()) {
            throw new DomainException(ErrorCode.VARIANT_INACTIVE, "Inactive or unknown variants in order", inactive);
        }
        return items;
    }

    static String normalizePromo(String promoCode) {
        return promoCode == null || promoCode.isBlank() ? null : promoCode.strip().toUpperCase(Locale.ROOT);
    }

    /**
     * SHA-256 của nội dung đơn ở dạng chuẩn: dòng sắp theo variantId, mã khuyến mãi viết hoa, thông tin nhận
     * hàng. Mỗi trường có tiền tố độ dài để hai nội dung khác nhau không ghép thành cùng một chuỗi.
     */
    static String requestHash(List<OrderLine> lines, String promoCode, ShippingInfo shipping) {
        var canonical = new StringBuilder();
        lines.stream().sorted(Comparator.comparing(l -> l.variantId().toString()))
                .forEach(l -> canonical.append(l.variantId()).append(':').append(l.quantity()).append(';'));
        for (String field : new String[] {promoCode == null ? "" : promoCode, shipping.name(), shipping.phone(),
                shipping.address()}) {
            canonical.append('|').append(field.length()).append(':').append(field);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the JDK", e);
        }
    }
}
