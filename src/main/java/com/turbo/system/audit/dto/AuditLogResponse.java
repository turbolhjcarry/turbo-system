package com.turbo.system.audit.dto;

import com.turbo.system.audit.entity.AuditLog;
import java.time.Instant;

public record AuditLogResponse(
        Long id,
        String requestId,
        String actor,
        String action,
        String entityType,
        String entityId,
        String detail,
        String ip,
        Instant createdAt) {

    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getRequestId(), log.getActor(), log.getAction(),
                log.getEntityType(), log.getEntityId(), log.getDetail(), log.getIp(), log.getCreatedAt());
    }
}
