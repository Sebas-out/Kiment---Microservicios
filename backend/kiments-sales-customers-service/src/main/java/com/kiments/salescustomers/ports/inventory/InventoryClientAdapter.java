package com.kiments.salescustomers.ports.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.kiments.salescustomers.config.CatalogClientProperties;
import com.kiments.salescustomers.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.UUID;

@Component
public class InventoryClientAdapter implements InventoryClientPort {

    private static final Logger log = LoggerFactory.getLogger(InventoryClientAdapter.class);

    private final RestClient restClient;
    private final CatalogClientProperties properties;

    public InventoryClientAdapter(CatalogClientProperties properties) {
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
    public SaleStockDeductionResponse deductStock(SaleStockDeductionRequest request, String idempotencyKey, String bearerToken) {
        final String uri = "/api/v1/stock/sales/deduct";
        try {
            JsonNode root = restClient.post()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, formatBearer(bearerToken))
                    .header("Idempotency-Key", idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        if (res.getStatusCode() == HttpStatus.NOT_FOUND) {
                            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_CONTRACT_UNAVAILABLE",
                                    "El microservicio de Inventario (MS-02) no tiene implementado el endpoint de descuento atómico " + uri +
                                    ". Esta dependencia externa bloquea la confirmación definitiva de la venta.");
                        }
                        if (res.getStatusCode() == HttpStatus.CONFLICT) {
                            throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                                    "Stock insuficiente en la sucursal para completar la venta de los productos solicitados");
                        }
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVENTORY_CLIENT_ERROR",
                                "Error retornado por Inventario: " + res.getStatusCode());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                                "El servicio de Inventario falló internamente durante el descuento de existencias");
                    })
                    .body(JsonNode.class);

            if (root == null) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                        "Respuesta vacía del servicio de Inventario");
            }

            return new SaleStockDeductionResponse(
                    UUID.fromString(root.path("operationId").asText(UUID.randomUUID().toString())),
                    UUID.fromString(root.path("saleId").asText(request.saleId().toString())),
                    root.path("status").asText("DEDUCTED"),
                    root.hasNonNull("processedAt") ? Instant.parse(root.get("processedAt").asText()) : Instant.now()
            );

        } catch (ApiException e) {
            throw e;
        } catch (ResourceAccessException e) {
            log.error("Fallo de red o timeout conectando a Inventario en {}: {}", properties.getBaseUri() + uri, e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                    "No se pudo contactar al servicio de Inventario o se excedió el tiempo de espera. La venta permanece en estado recuperable.");
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_CONTRACT_UNAVAILABLE",
                        "El microservicio de Inventario (MS-02) no tiene implementado el endpoint de descuento atómico " + uri +
                        ". Esta dependencia externa bloquea la confirmación definitiva de la venta.");
            }
            log.warn("Error HTTP de Inventario: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                    "Respuesta de error inesperada del servicio de Inventario: " + e.getStatusCode());
        }
    }

    @Override
    public SaleStockReturnResponse returnStock(SaleStockReturnRequest request, String idempotencyKey, String bearerToken) {
        final String uri = "/api/v1/stock/sales/return";
        try {
            JsonNode root = restClient.post()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, formatBearer(bearerToken))
                    .header("Idempotency-Key", idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        if (res.getStatusCode() == HttpStatus.NOT_FOUND) {
                            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_CONTRACT_UNAVAILABLE",
                                    "El microservicio de Inventario (MS-02) no tiene implementado el endpoint de devolución " + uri);
                        }
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVENTORY_CLIENT_ERROR",
                                "Error retornado por Inventario en devolución: " + res.getStatusCode());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                                "El servicio de Inventario falló internamente durante la devolución de stock");
                    })
                    .body(JsonNode.class);

            if(root==null || !root.hasNonNull("saleId") || !request.saleId().toString().equals(root.path("saleId").asText()) || !"RETURNED".equals(root.path("status").asText()))throw new ApiException(HttpStatus.BAD_GATEWAY,"INVENTORY_INVALID_RESPONSE","Inventario no confirmó la devolución de esta venta.");
            return new SaleStockReturnResponse(
                    UUID.fromString(root.path("operationId").asText(UUID.randomUUID().toString())),
                    UUID.fromString(root.path("saleId").asText(request.saleId().toString())),
                    root.path("status").asText("RETURNED"),
                    root.hasNonNull("processedAt") ? Instant.parse(root.get("processedAt").asText()) : Instant.now()
            );
        } catch (ApiException e) {
            throw e;
        } catch (ResourceAccessException e) {
            log.error("Fallo de red conectando a Inventario en {}: {}", properties.getBaseUri() + uri, e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                    "No se pudo contactar al servicio de Inventario para la devolución de stock.");
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_CONTRACT_UNAVAILABLE",
                        "El microservicio de Inventario (MS-02) no tiene implementado el endpoint de devolución " + uri);
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE",
                    "Respuesta de error inesperada del servicio de Inventario: " + e.getStatusCode());
        }
    }

    @Override
    public InventoryOperationStatus getOperationStatus(UUID saleId, String bearerToken) {
        String uri = "/api/v1/stock/sales/operations/" + saleId;
        try {
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, formatBearer(bearerToken))
                    .retrieve()
                    .body(JsonNode.class);

            if (root == null) {
                return null;
            }

            return new InventoryOperationStatus(
                    UUID.fromString(root.get("operationId").asText()),
                    UUID.fromString(root.get("saleId").asText()),
                    root.path("status").asText(""),
                    root.hasNonNull("processedAt") ? Instant.parse(root.get("processedAt").asText()) : Instant.now()
            );
        } catch (Exception e) {
            log.warn("No se pudo consultar el estado de la operación de stock para saleId {}: {}", saleId, e.getMessage());
            return null;
        }
    }

    private String formatBearer(String token) {
        if (token == null) return "";
        return token.startsWith("Bearer ") ? token : "Bearer " + token;
    }
}
