package com.kiments.billing.invoice;

import com.fasterxml.jackson.databind.JsonNode;
import com.kiments.billing.common.ApiException;
import com.kiments.billing.config.BillingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import java.time.Duration;
import java.util.*;

/** Read-only adapter. Uses the caller's token: never escalates to a service account. */
@Component
public class InvoiceSalesDirectory {
    private final RestClient client;
    public InvoiceSalesDirectory(BillingProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        String base = properties.ms03() == null || properties.ms03().baseUri() == null
                ? "http://localhost:8083" : properties.ms03().baseUri();
        client = RestClient.builder().baseUrl(base).requestFactory(factory).build();
    }
    public JsonNode get(String path, String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) throw unavailable();
        try {
            JsonNode result = client.get().uri(path).header("Authorization", authorization).retrieve().body(JsonNode.class);
            if (result == null) throw unavailable();
            return result;
        } catch (org.springframework.web.client.RestClientException e) { throw unavailable(); }
    }
    public Map<UUID, JsonNode> matching(UUID customer, UUID seller, UUID branch, String authorization) {
        Map<UUID, JsonNode> rows = new LinkedHashMap<>();
        for (int page = 0; page < 100; page++) {
            var uri = UriComponentsBuilder.fromPath("/api/v1/sales").queryParam("page", page).queryParam("size", 100);
            if (customer != null) uri.queryParam("customerId", customer);
            if (seller != null) uri.queryParam("sellerId", seller);
            if (branch != null) uri.queryParam("branchId", branch);
            JsonNode data = get(uri.build().toUriString(), authorization);
            if (!data.path("content").isArray()) throw unavailable();
            for (JsonNode row : data.path("content")) rows.put(UUID.fromString(row.path("id").asText()), row);
            if (page + 1 >= data.path("totalPages").asInt(1)) return rows;
        }
        throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FILTER_TOO_BROAD",
                "Hay demasiadas ventas para este filtro. Selecciona también una sucursal o un cliente.");
    }
    public static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SALES_DIRECTORY_UNAVAILABLE",
                "No se pudieron consultar los datos de Ventas. Verifica que MS-03 esté encendido y que tengas permiso de lectura de ventas.");
    }
}
