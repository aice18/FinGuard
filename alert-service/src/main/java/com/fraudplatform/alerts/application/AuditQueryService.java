package com.fraudplatform.alerts.application;

import java.util.List;
import java.util.Optional;

/** Use case: admin/supervisor query over the tamper-evident audit trail. */
public class AuditQueryService {

    private static final int DEFAULT_LIMIT = 100;

    private final AuditLogRepository auditLog;

    public AuditQueryService(AuditLogRepository auditLog) {
        this.auditLog = auditLog;
    }

    public List<TamperEvidentAuditRecord> query(Optional<String> alertId, int limit) {
        int clamped = Math.clamp(limit, 1, 500);
        return alertId
                .filter(id -> !id.isBlank())
                .map(auditLog::findByEntityId)
                .orElseGet(() -> auditLog.findRecent(Math.min(clamped, DEFAULT_LIMIT)));
    }
}
