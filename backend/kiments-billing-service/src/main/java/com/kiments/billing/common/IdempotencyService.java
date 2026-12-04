package com.kiments.billing.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public String computeHash(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("No se pudo calcular el hash determinístico de la solicitud", e);
        }
    }

    @Transactional(readOnly = true)
    public Optional<IdempotencyRecord> find(String key, String operationName) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return repository.findByIdempotencyKeyAndOperationName(key.trim(), operationName);
    }

    public void validateNotConflicting(IdempotencyRecord existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "IDEMPOTENCY_KEY_CONFLICT",
                    "La clave de idempotencia ya fue utilizada previamente con un contenido diferente"
            );
        }
    }

    public <T> T deserialize(IdempotencyRecord record, Class<T> type) {
        try {
            return objectMapper.readValue(record.getResponseBody(), type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo deserializar la respuesta idempotente almacenada", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String key, String operationName, String resourceType, String resourceId,
                       String requestHash, int status, Object response) {
        if (key == null || key.isBlank()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo serializar la respuesta de idempotencia", e);
        }
        repository.save(new IdempotencyRecord(
                UUID.randomUUID(), key.trim(), operationName, resourceType, resourceId, requestHash, status, json
        ));
    }
}
