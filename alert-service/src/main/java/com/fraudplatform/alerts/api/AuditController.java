package com.fraudplatform.alerts.api;

import com.fraudplatform.alerts.application.AuditQueryService;
import com.fraudplatform.alerts.application.TamperEvidentAuditRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tamper-evident audit trail endpoint (ADMIN / SUPERVISOR only). */
@RestController
@RequestMapping("/api/v1/audit")
class AuditController {

    private final AuditQueryService queries;

    AuditController(AuditQueryService queries) {
        this.queries = queries;
    }

    @GetMapping
    List<TamperEvidentAuditRecord> list(
            @RequestParam Optional<String> alertId,
            @RequestParam(defaultValue = "50") int limit) {
        return queries.query(alertId, limit);
    }
}
