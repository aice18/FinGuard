package com.fraudplatform.alerts.application;

import java.time.Instant;
import java.util.List;

/** Outbound port for the append-only, hash-chained audit_log table. */
public interface AuditLogRepository {

    void append(String actor, String action, String entity, String entityId, String details, Instant at);

    List<TamperEvidentAuditRecord> findByEntityId(String entityId);

    List<TamperEvidentAuditRecord> findRecent(int limit);
}
