package com.atharvsinha.ledgerflow.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(UUID id, UUID actorId, AuditAction action, String entityType, String entityId,
                               String details, Instant createdAt) {

    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getActorId(), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getDetails(), log.getCreatedAt());
    }
}
