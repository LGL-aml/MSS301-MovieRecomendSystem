package com.movie.userservice.service;

import java.util.UUID;

public interface AuditService {

    void log(UUID actorAccountId, String action, String entityType, String entityId, String detail);
}
