package com.fraudplatform.alerts.application;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Use case: generates (or serves cached) policy-grounded AI explanations for an alert, recording
 * every invocation in the tamper-evident audit log.
 */
public class ExplainAlertService {

    private final AlertRepository alerts;
    private final ExplanationRepository explanations;
    private final ExplainerClient explainerClient;
    private final AuditLogRepository auditLog;
    private final Clock clock;

    public ExplainAlertService(
            AlertRepository alerts,
            ExplanationRepository explanations,
            ExplainerClient explainerClient,
            AuditLogRepository auditLog,
            Clock clock) {
        this.alerts = alerts;
        this.explanations = explanations;
        this.explainerClient = explainerClient;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    public AlertExplanationView explain(UUID alertId, String actor, String analystContext, boolean forceRefresh) {
        AlertView alert = alerts.findById(alertId).orElseThrow(() -> new AlertNotFoundException(alertId));
        if (!forceRefresh && (analystContext == null || analystContext.isBlank())) {
            Optional<AlertExplanationView> cached = explanations.findByAlertId(alertId);
            if (cached.isPresent()) {
                return cached.get();
            }
        }
        AlertExplanationView result = explainerClient.explain(alert, analystContext)
                .orElseGet(() -> fallbackExplanation(alert));
        if (!"FALLBACK_RULES_ONLY".equals(result.status())) {
            explanations.save(result);
        }
        auditLog.append(
                actor,
                "AI_EXPLAIN",
                "ALERT",
                alertId.toString(),
                "status=%s provider=%s injectionDetected=%s piiRedacted=%d"
                        .formatted(result.status(), result.provider(), result.injectionDetected(), result.piiRedactedCount()),
                clock.instant());
        return result;
    }

    private AlertExplanationView fallbackExplanation(AlertView alert) {
        String rules = alert.ruleHits().isEmpty()
                ? "none"
                : alert.ruleHits().stream().map(RuleHitView::code).collect(Collectors.joining(", "));
        return new AlertExplanationView(
                alert.id(),
                "FALLBACK_RULES_ONLY",
                "Explainer service unavailable; showing deterministic fallback. Alert scored "
                        + alert.riskScore() + "/100 (" + alert.decision() + ") with triggered rules: " + rules + ".",
                "Inspect rule hits and 24h account history manually before disposition.",
                List.of(),
                0.0,
                "rules-fallback",
                "unavailable",
                false,
                0,
                true,
                clock.instant());
    }
}
