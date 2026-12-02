package com.fraudplatform.alerts.application;

import com.fraudplatform.alerts.domain.AlertStatus;
import java.time.Instant;

/** One row of the alert's audit trail, optionally carrying the analyst's decision rationale. */
public record AuditEntry(AlertStatus fromStatus, AlertStatus toStatus, String actor, Instant at, String comment) {

    public AuditEntry(AlertStatus fromStatus, AlertStatus toStatus, String actor, Instant at) {
        this(fromStatus, toStatus, actor, at, null);
    }
}
