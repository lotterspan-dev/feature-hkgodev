package com.shopflow.order.infrastructure.client;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.shopflow.common.correlation.CorrelationIds;
import com.shopflow.common.error.DomainException;
import com.shopflow.common.error.ErrorCode;
import com.shopflow.order.domain.Money;
import com.shopflow.order.domain.port.CatalogClient;

/**
 * {@code GET /variants?ids=} của catalog (6.2) bằng RestClient (ADR 0001). Timeout kết nối 1 s, đọc 2 s,
 * thử lại 2 lần khi lỗi mạng hoặc 5xx; vẫn lỗi thì DEPENDENCY_UNAVAILABLE (503) và không tạo đơn (8.5).
 * Chuyển tiếp Accept-Language của khách và X-Correlation-Id.
 */
@Component
public class RestCatalogClient implements CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(RestCatalogClient.class);
    static final int RETRIES = 2;

    private final RestClient http;

    public RestCatalogClient(@Value("${catalog.client.base-url:http://catalog-service:8082}") String baseUrl,
            @Value("${catalog.client.connect-timeout:1s}") Duration connectTimeout,
            @Value("${catalog.client.read-timeout:2s}") Duration readTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    /** Một phần tử của phản hồi; trường lạ bị bỏ qua. */
    record VariantView(UUID variantId, String sku, long priceVnd, boolean active, String productName) {
    }

    @Override
    public Map<UUID, CatalogVariant> findVariants(Collection<UUID> ids, String language) {
        String joined = ids.stream().map(UUID::toString).collect(Collectors.joining(","));
        RestClientException last = null;
        for (int attempt = 0; attempt <= RETRIES; attempt++) {
            try {
                List<VariantView> body = http.get()
                        .uri(b -> b.path("/variants").queryParam("ids", joined).build())
                        .header(HttpHeaders.ACCEPT_LANGUAGE, language)
                        .header(CorrelationIds.HEADER, CorrelationIds.currentOrNew())
                        .retrieve()
                        .body(new ParameterizedTypeReference<List<VariantView>>() { });
                var result = new LinkedHashMap<UUID, CatalogVariant>();
                for (VariantView v : body == null ? List.<VariantView>of() : body) {
                    result.put(v.variantId(),
                            new CatalogVariant(v.variantId(), v.sku(), Money.of(v.priceVnd()), v.active(), v.productName()));
                }
                return result;
            } catch (ResourceAccessException | HttpServerErrorException e) {
                last = e;
                log.warn("Catalog call failed (attempt {}/{}): {}", attempt + 1, RETRIES + 1, e.getMessage());
            } catch (RestClientException e) {
                last = e;
                break;   // 4xx hoặc phản hồi sai định dạng: thử lại không giúp gì
            }
        }
        var error = new DomainException(ErrorCode.DEPENDENCY_UNAVAILABLE, "catalog-service unavailable");
        error.initCause(last);
        throw error;
    }
}
