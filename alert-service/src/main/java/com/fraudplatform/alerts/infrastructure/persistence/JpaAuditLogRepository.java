package com.fraudplatform.alerts.infrastructure.persistence;

import com.fraudplatform.alerts.application.AuditLogRepository;
import com.fraudplatform.alerts.application.TamperEvidentAuditRecord;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hash-chained, append-only PostgreSQL audit log. Each row hashes the previous row's
 * {@code payload_hash} alongside the current event fields for tamper evidence.
 */
public class JpaAuditLogRepository implements AuditLogRepository {

    private static final String GENESIS_HASH = "0".repeat(64);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JpaAuditLogRepository(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Override
    public void append(String actor, String action, String entity, String entityId, String details, Instant at) {
        tx.executeWithoutResult(status -> appendInCurrentTx(actor, action, entity, entityId, details, at));
    }

    /** Appends inside an already-active transaction (e.g., alert transition). */
    public void appendInCurrentTx(String actor, String action, String entity, String entityId, String details, Instant at) {
        List<String> latest = jdbc.query(
                "SELECT payload_hash FROM audit_log ORDER BY id DESC LIMIT 1",
                (rs, i) -> rs.getString("payload_hash"));
        String prevHash = latest.isEmpty() ? GENESIS_HASH : latest.getFirst();
        String safeDetails = details == null ? "" : details;
        String payloadHash = sha256(prevHash + "|" + actor + "|" + action + "|" + entity + "|" + entityId + "|"
                + safeDetails + "|" + at.toString());
        jdbc.update("""
                INSERT INTO audit_log (actor, action, entity, entity_id, payload_hash, prev_hash, details, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                actor, action, entity, entityId, payloadHash, prevHash, safeDetails, Timestamp.from(at));
    }

    @Override
    public List<TamperEvidentAuditRecord> findByEntityId(String entityId) {
        return jdbc.query("""
                SELECT id, actor, action, entity, entity_id, payload_hash, prev_hash, details, created_at
                FROM audit_log
                WHERE entity_id = ?
                ORDER BY created_at DESC, id DESC""",
                (rs, i) -> mapRow(rs),
                entityId);
    }

    @Override
    public List<TamperEvidentAuditRecord> findRecent(int limit) {
        return jdbc.query("""
                SELECT id, actor, action, entity, entity_id, payload_hash, prev_hash, details, created_at
                FROM audit_log
                ORDER BY created_at DESC, id DESC
                LIMIT ?""",
                (rs, i) -> mapRow(rs),
                limit);
    }

    private static TamperEvidentAuditRecord mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new TamperEvidentAuditRecord(
                rs.getLong("id"),
                rs.getString("actor"),
                rs.getString("action"),
                rs.getString("entity"),
                rs.getString("entity_id"),
                rs.getString("payload_hash"),
                rs.getString("prev_hash"),
                rs.getString("details"),
                rs.getTimestamp("created_at").toInstant());
    }

    static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
