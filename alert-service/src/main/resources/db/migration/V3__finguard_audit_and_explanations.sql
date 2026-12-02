-- FinGuard additions to alert-service schema:
--   1. ML top feature contributions on alert
--   2. Analyst decision comments on alert_event
--   3. Tamper-evident hash-chained audit_log with DB-level immutability trigger
--   4. Cached policy-grounded AI explanations (alert_explanation)

ALTER TABLE alert
    ADD COLUMN IF NOT EXISTS ml_top_features text;

ALTER TABLE alert_event
    ADD COLUMN IF NOT EXISTS comment text;

CREATE TABLE IF NOT EXISTS audit_log (
    id           bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor        varchar(64) NOT NULL,
    action       varchar(40) NOT NULL,
    entity       varchar(32) NOT NULL,
    entity_id    varchar(64) NOT NULL,
    payload_hash varchar(64) NOT NULL,
    prev_hash    varchar(64) NOT NULL,
    details      text        NOT NULL,
    created_at   timestamptz NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_audit_log_entity ON audit_log (entity_id, created_at DESC, id DESC);

-- Enforce append-only immutability at the PostgreSQL layer (not just in application code).
CREATE OR REPLACE FUNCTION prevent_audit_log_mutation()
RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is strictly append-only: % is prohibited', TG_OP;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_log_immutable ON audit_log;
CREATE TRIGGER trg_audit_log_immutable
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION prevent_audit_log_mutation();

CREATE TABLE IF NOT EXISTS alert_explanation (
    alert_id           uuid         PRIMARY KEY REFERENCES alert (id),
    status             varchar(40)  NOT NULL,
    summary            text         NOT NULL,
    recommended_focus  text         NOT NULL,
    citations_json     text         NOT NULL,
    confidence         numeric(5,3) NOT NULL,
    provider           varchar(40)  NOT NULL,
    prompt_hash        varchar(64)  NOT NULL,
    injection_detected boolean      NOT NULL,
    pii_redacted_count integer      NOT NULL,
    citations_verified boolean      NOT NULL,
    generated_at       timestamptz  NOT NULL
);
