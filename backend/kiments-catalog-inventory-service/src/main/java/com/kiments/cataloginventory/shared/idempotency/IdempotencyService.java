package com.kiments.cataloginventory.shared.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.cataloginventory.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private final IdempotencyRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper.copy().findAndRegisterModules();
    }

    public static String computeHash(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((payload != null ? payload : "").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 no disponible", e);
        }
    }

    public String hashPayload(Object requestObject) {
        try {
            return computeHash(objectMapper.writeValueAsString(requestObject));
        } catch (Exception e) {
            return computeHash(String.valueOf(requestObject));
        }
    }

    public <T> Optional<T> findExistingResponse(String idempotencyKey, String endpoint, String currentHash, Class<T> responseClass) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }

        Optional<IdempotencyRecord> existing = repository.findByIdempotencyKeyAndEndpoint(idempotencyKey.trim(), endpoint);
        if (existing.isEmpty()) {
            return Optional.empty();
        }

        IdempotencyRecord record = existing.get();
        if (!record.getRequestHash().equals(currentHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "Se envió la misma Idempotency-Key con un contenido de petición diferente");
        }

        try {
            return Optional.of(objectMapper.readValue(record.getResponseBody(), responseClass));
        } catch (Exception e) {
            log.error("Error al deserializar respuesta idempotente almacenada: {}", e.getMessage());
            throw new RuntimeException("Error al deserializar respuesta idempotente almacenada", e);
        }
    }

    public void recordInCurrentTransaction(String idempotencyKey, UUID actorUserId, String endpoint,
                                           String requestHash, int statusCode, Object response) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }

        try {
            String resultJson = objectMapper.writeValueAsString(response);
            IdempotencyRecord record = new IdempotencyRecord(
                    UUID.randomUUID(),
                    idempotencyKey.trim(),
                    actorUserId,
                    endpoint,
                    requestHash,
                    statusCode,
                    resultJson,
                    Instant.now()
            );
            repository.save(record);
        } catch (Exception e) {
            log.warn("No se pudo registrar la clave de idempotencia en la transacción actual: {}", e.getMessage());
        }
    }

    public <T> T executeIdempotent(
            String idempotencyKey,
            UUID actorUserId,
            String endpoint,
            Object requestObject,
            Class<T> responseClass,
            Supplier<T> executionBlock) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return executionBlock.get();
        }

        String payloadStr;
        try {
            payloadStr = objectMapper.writeValueAsString(requestObject);
        } catch (Exception e) {
            payloadStr = String.valueOf(requestObject);
        }
        String currentHash = computeHash(payloadStr);

        Optional<IdempotencyRecord> existing = repository.findByIdempotencyKeyAndActorUserIdAndEndpoint(
                idempotencyKey, actorUserId, endpoint);

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(currentHash)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Se envió la misma Idempotency-Key con un contenido de petición diferente");
            }
            try {
                return objectMapper.readValue(record.getResponseBody(), responseClass);
            } catch (Exception e) {
                throw new RuntimeException("Error al deserializar respuesta idempotente almacenada", e);
            }
        }

        T result = executionBlock.get();

        try {
            String resultJson = objectMapper.writeValueAsString(result);
            IdempotencyRecord newRecord = new IdempotencyRecord(
                    UUID.randomUUID(),
                    idempotencyKey,
                    actorUserId,
                    endpoint,
                    currentHash,
                    HttpStatus.OK.value(),
                    resultJson,
                    Instant.now()
            );
            saveRecordInNewTransaction(newRecord);
        } catch (Exception ignored) {
            // Si ocurre colisión en la inserción de idempotencia, se ignora pues la operación ya ocurrió
        }

        return result;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveRecordInNewTransaction(IdempotencyRecord record) {
        repository.save(record);
    }
}
