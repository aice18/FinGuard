-- Composite index serving status + risk_score >= ? filtering and score-ordered triage.
CREATE INDEX IF NOT EXISTS ix_alert_status_risk ON alert (status, risk_score DESC, created_at DESC, id DESC);
