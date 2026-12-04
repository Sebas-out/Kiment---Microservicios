package com.kiments.salescustomers.audit;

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

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(String entityName, UUID entityId, String action, String performedBy, String details) {
        AuditLog entry = new AuditLog(UUID.randomUUID(), entityName, entityId, action, performedBy, details);
        repository.save(entry);
    }
}
