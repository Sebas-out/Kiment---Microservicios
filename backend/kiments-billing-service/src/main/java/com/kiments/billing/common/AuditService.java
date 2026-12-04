package com.kiments.billing.common;

import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void log(String entityName, UUID entityId, String action, String actorId, String details) {
        String correlationId = MDC.get("correlationId");
        repository.save(new AuditLog(UUID.randomUUID(), entityName, entityId, action, actorId, correlationId, details));
    }
}
