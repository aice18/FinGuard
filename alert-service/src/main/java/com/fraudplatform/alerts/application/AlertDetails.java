package com.fraudplatform.alerts.application;

import java.util.List;

/** Alert detail response combining state, audit history, and optional cached AI explanation. */
public record AlertDetails(AlertView alert, List<AuditEntry> history, AlertExplanationView explanation) {

    public AlertDetails(AlertView alert, List<AuditEntry> history) {
        this(alert, history, null);
    }
}
