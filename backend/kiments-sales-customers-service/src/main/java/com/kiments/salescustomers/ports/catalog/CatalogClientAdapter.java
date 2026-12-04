package com.kiments.salescustomers.ports.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.kiments.salescustomers.config.CatalogClientProperties;
import com.kiments.salescustomers.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class CatalogClientAdapter implements CatalogClientPort {

    private static final Logger log = LoggerFactory.getLogger(CatalogClientAdapter.class);

    private final RestClient restClient;
    private final CatalogClientProperties properties;

    public CatalogClientAdapter(CatalogClientProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeout());
        factory.setReadTimeout(properties.getReadTimeout());
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUri())
                .requestFactory(factory)
                .build();
    }

    @Override
    public VariantSnapshot getVariant(UUID variantId, UUID branchId, String bearerToken) {
        String uri = "/api/v1/variants/" + variantId + (branchId != null ? "?branchId=" + branchId : "");
        try {
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, formatBearer(bearerToken))
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        if (res.getStatusCode() == HttpStatus.NOT_FOUND) {
                            throw new ApiException(HttpStatus.NOT_FOUND, "VARIANT_NOT_FOUND",
                                    "La variante del producto con ID " + variantId + " no existe en el Catálogo");
                        }
                        if (res.getStatusCode() == HttpStatus.FORBIDDEN) {
                            throw new ApiException(HttpStatus.FORBIDDEN, "CATALOG_ACCESS_DENIED",
                                    "No cuenta con permisos de lectura en el catálogo de productos");
                        }
                        throw new ApiException(HttpStatus.BAD_REQUEST, "CATALOG_CLIENT_ERROR",
                                "Error al consultar la variante en Catálogo: " + res.getStatusCode());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CATALOG_SERVICE_UNAVAILABLE",
                                "El servicio de Catálogo falló internamente al consultar la variante");
                    })
                    .body(JsonNode.class);

            if (root == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "VARIANT_NOT_FOUND", "Variante no encontrada");
            }

            Map<UUID, Integer> stockByBranch = new HashMap<>();
            if (root.has("stockByBranch") && root.get("stockByBranch").isObject()) {
                root.get("stockByBranch").fields().forEachRemaining(entry -> {
                    try {
                        stockByBranch.put(UUID.fromString(entry.getKey()), entry.getValue().asInt(0));
                    } catch (IllegalArgumentException ignored) {}
                });
            }

            BigDecimal price = root.hasNonNull("price") ? new BigDecimal(root.get("price").asText()) : BigDecimal.ZERO;
            BigDecimal wholesalePrice = root.hasNonNull("wholesalePrice") ? new BigDecimal(root.get("wholesalePrice").asText()) : price;

            return new VariantSnapshot(
                    UUID.fromString(root.get("id").asText()),
                    UUID.fromString(root.get("productId").asText()),
                    root.path("productName").asText(""),
                    root.path("colorName").asText(""),
                    root.path("colorHex").asText(""),
                    root.path("sizeName").asText(""),
                    root.path("sku").asText(""),
                    root.path("barcode").asText(""),
                    price,
                    wholesalePrice,
                    root.path("enabled").asBoolean(true),
                    root.path("totalStock").asInt(0),
                    stockByBranch
            );

        } catch (ResourceAccessException e) {
            log.error("Error de conexión al consultar Catálogo en {}: {}", properties.getBaseUri() + uri, e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CATALOG_SERVICE_UNAVAILABLE",
                    "El servicio de Catálogo e Inventario no está disponible temporalmente.");
        } catch (RestClientResponseException e) {
            log.warn("Error HTTP de Catálogo: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CATALOG_SERVICE_UNAVAILABLE",
                    "Error al comunicarse con el servicio de Catálogo.");
        }
    }

    private String formatBearer(String token) {
        if (token == null) return "";
        return token.startsWith("Bearer ") ? token : "Bearer " + token;
    }
}
