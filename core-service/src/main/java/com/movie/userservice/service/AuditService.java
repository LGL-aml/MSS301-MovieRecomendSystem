package com.movie.userservice.service;

import com.movie.userservice.entity.AuditLog;
import com.movie.userservice.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    /**
     * Record an audit entry. Uses REQUIRES_NEW so an audit write never rolls back the
     * business transaction, and swallows failures so auditing is best-effort.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(UUID actorAccountId, String action, String entityType, String entityId, String detail) {
        try {
            auditLogRepository.save(AuditLog.builder()
                    .actorAccountId(actorAccountId)
                    .action(action)
                    .entityType(entityType)
                    .entityId(entityId)
                    .detail(detail)
                    .build());
        } catch (Exception e) {
            log.warn("Failed to write audit log [{}]: {}", action, e.getMessage());
        }
    }
}
