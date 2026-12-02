package com.fraudplatform.alerts.application;

import java.time.Instant;

/** Hash-chained, append-only audit trail entry persisted in PostgreSQL. */
public record TamperEvidentAuditRecord(
        long id,
        String actor,
        String action,
        String entity,
        String entityId,
        String payloadHash,
        String prevHash,
        String details,
        Instant createdAt) {}
