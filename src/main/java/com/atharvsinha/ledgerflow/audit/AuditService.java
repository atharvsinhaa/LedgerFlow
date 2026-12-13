package com.atharvsinha.ledgerflow.audit;

import com.atharvsinha.ledgerflow.common.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /**
     * Joins the caller's transaction (MANDATORY): the audit row is committed together with the business
     * change, or rolled back with it, so the audit trail can never disagree with the data.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, AuditAction action, String entityType, UUID entityId, String details) {
        repository.save(new AuditLog(actorId, action, entityType,
                entityId == null ? null : entityId.toString(), details));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(Pageable pageable) {
        return PageResponse.of(repository.findAllByOrderByCreatedAtDesc(pageable), AuditLogResponse::from);
    }
}
