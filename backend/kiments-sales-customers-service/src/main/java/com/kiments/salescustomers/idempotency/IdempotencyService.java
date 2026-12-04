package com.kiments.salescustomers.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.salescustomers.exception.ApiException;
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

@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public String computeHash(Object request) {
        if (request == null) {
            return "empty";
        }
        try {
            String json = objectMapper.writeValueAsString(request);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            return String.valueOf(request.hashCode());
        }
    }

    @Transactional(readOnly = true)
    public Optional<IdempotencyRecord> find(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        return repository.findByIdempotencyKey(idempotencyKey.trim());
    }

    public void validateNotConflicting(Optional<IdempotencyRecord> existingOpt, String currentRequestHash) {
        if (existingOpt.isPresent()) {
            IdempotencyRecord existing = existingOpt.get();
            if (!existing.getRequestHash().equals(currentRequestHash)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD",
                        "La clave de idempotencia enviada ya fue utilizada previamente con un cuerpo de solicitud diferente"
                );
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String idempotencyKey, String resourceType, String resourceId, String requestHash, int statusCode, Object responseBody) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(responseBody);
        } catch (JsonProcessingException e) {
            bodyJson = "{}";
        }

        IdempotencyRecord record = new IdempotencyRecord(
                UUID.randomUUID(),
                idempotencyKey.trim(),
                resourceType,
                resourceId,
                requestHash,
                statusCode,
                bodyJson,
                Instant.now()
        );
        repository.save(record);
    }
}
