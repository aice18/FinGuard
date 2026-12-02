package com.fraudplatform.alerts.infrastructure.persistence;

import com.fraudplatform.alerts.application.AlertExplanationView;
import com.fraudplatform.alerts.application.ExplanationRepository;
import com.fraudplatform.alerts.application.PolicyCitationView;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** PostgreSQL persistence for cached RAG policy explanations. */
public class JpaExplanationRepository implements ExplanationRepository {

    private final JdbcTemplate jdbc;
    private final JsonMapper mapper;

    public JpaExplanationRepository(JdbcTemplate jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public Optional<AlertExplanationView> findByAlertId(UUID alertId) {
        List<AlertExplanationView> rows = jdbc.query("""
                SELECT alert_id, status, summary, recommended_focus, citations_json, confidence, provider,
                       prompt_hash, injection_detected, pii_redacted_count, citations_verified, generated_at
                FROM alert_explanation
                WHERE alert_id = ?""",
                (rs, i) -> new AlertExplanationView(
                        rs.getObject("alert_id", UUID.class),
                        rs.getString("status"),
                        rs.getString("summary"),
                        rs.getString("recommended_focus"),
                        readCitations(rs.getString("citations_json")),
                        rs.getDouble("confidence"),
                        rs.getString("provider"),
                        rs.getString("prompt_hash"),
                        rs.getBoolean("injection_detected"),
                        rs.getInt("pii_redacted_count"),
                        rs.getBoolean("citations_verified"),
                        rs.getTimestamp("generated_at").toInstant()),
                alertId);
        return rows.stream().findFirst();
    }

    @Override
    public void save(AlertExplanationView e) {
        jdbc.update("""
                INSERT INTO alert_explanation (
                    alert_id, status, summary, recommended_focus, citations_json, confidence, provider,
                    prompt_hash, injection_detected, pii_redacted_count, citations_verified, generated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (alert_id) DO UPDATE SET
                    status = EXCLUDED.status,
                    summary = EXCLUDED.summary,
                    recommended_focus = EXCLUDED.recommended_focus,
                    citations_json = EXCLUDED.citations_json,
                    confidence = EXCLUDED.confidence,
                    provider = EXCLUDED.provider,
                    prompt_hash = EXCLUDED.prompt_hash,
                    injection_detected = EXCLUDED.injection_detected,
                    pii_redacted_count = EXCLUDED.pii_redacted_count,
                    citations_verified = EXCLUDED.citations_verified,
                    generated_at = EXCLUDED.generated_at""",
                e.alertId(),
                e.status(),
                e.summary(),
                e.recommendedFocus(),
                writeCitations(e.citations()),
                e.confidence(),
                e.provider(),
                e.promptHash(),
                e.injectionDetected(),
                e.piiRedactedCount(),
                e.citationsVerified(),
                Timestamp.from(e.generatedAt()));
    }

    private List<PolicyCitationView> readCitations(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return mapper.readValue(json, mapper.getTypeFactory().constructCollectionType(List.class, PolicyCitationView.class));
        } catch (JacksonException e) {
            return List.of();
        }
    }

    private String writeCitations(List<PolicyCitationView> citations) {
        return mapper.writeValueAsString(citations);
    }
}
