package com.fraudplatform.alerts.application;

import static com.fraudplatform.alerts.application.AlertFixtures.NOW;
import static com.fraudplatform.alerts.application.AlertFixtures.alert;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fraudplatform.alerts.domain.AlertStatus;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExplainAlertServiceTest {

    private static final UUID ID = UUID.fromString("7d9c2f4e-1a2b-4c3d-8e9f-0a1b2c3d4e5f");

    @Mock
    private AlertRepository alerts;

    @Mock
    private ExplanationRepository explanations;

    @Mock
    private ExplainerClient explainerClient;

    @Mock
    private AuditLogRepository auditLog;

    private ExplainAlertService service() {
        return new ExplainAlertService(alerts, explanations, explainerClient, auditLog,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Serves cached explanation without calling remote explainer-service")
    void returnsCachedExplanation() {
        AlertExplanationView cached = new AlertExplanationView(
                ID, "EXPLAINED", "Cached summary", "Focus", List.of(), 0.9, "local-grounded", "h1",
                false, 1, true, NOW);
        given(alerts.findById(ID)).willReturn(Optional.of(alert(ID, AlertStatus.OPEN, 0)));
        given(explanations.findByAlertId(ID)).willReturn(Optional.of(cached));

        AlertExplanationView out = service().explain(ID, "analyst-1", null, false);

        assertThat(out).isEqualTo(cached);
        verifyNoInteractions(explainerClient);
    }

    @Test
    @DisplayName("Persists remote RAG explanation and writes audit log entry")
    void persistsFreshExplanationAndAudits() {
        AlertView alertView = alert(ID, AlertStatus.OPEN, 0);
        AlertExplanationView remote = new AlertExplanationView(
                ID, "EXPLAINED", "Flagged under [POL-009].", "Check EDD",
                List.of(new PolicyCitationView("POL-009", "High Value", "9.1", "excerpt", 0.88)),
                0.88, "local-grounded", "h2", false, 1, true, NOW);
        given(alerts.findById(ID)).willReturn(Optional.of(alertView));
        given(explanations.findByAlertId(ID)).willReturn(Optional.empty());
        given(explainerClient.explain(alertView, null)).willReturn(Optional.of(remote));

        AlertExplanationView out = service().explain(ID, "analyst-1", null, false);

        assertThat(out.summary()).contains("POL-009");
        verify(explanations).save(remote);
        verify(auditLog).append(eq("analyst-1"), eq("AI_EXPLAIN"), eq("ALERT"), eq(ID.toString()), any(), eq(NOW));
    }

    @Test
    @DisplayName("Returns rules-only fallback without caching when remote explainer is unavailable")
    void fallsBackGracefullyWhenRemoteEmpty() {
        AlertView alertView = alert(ID, AlertStatus.OPEN, 0);
        given(alerts.findById(ID)).willReturn(Optional.of(alertView));
        given(explanations.findByAlertId(ID)).willReturn(Optional.empty());
        given(explainerClient.explain(alertView, null)).willReturn(Optional.empty());

        AlertExplanationView out = service().explain(ID, "analyst-1", null, false);

        assertThat(out.status()).isEqualTo("FALLBACK_RULES_ONLY");
        assertThat(out.summary()).contains("HIGH_AMOUNT");
        verify(explanations, never()).save(any());
        verify(auditLog).append(eq("analyst-1"), eq("AI_EXPLAIN"), eq("ALERT"), eq(ID.toString()), any(), eq(NOW));
    }
}
