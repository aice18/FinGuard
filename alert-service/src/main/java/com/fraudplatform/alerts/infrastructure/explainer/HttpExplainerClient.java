package com.fraudplatform.alerts.infrastructure.explainer;

import com.fraudplatform.alerts.application.AlertExplanationView;
import com.fraudplatform.alerts.application.AlertView;
import com.fraudplatform.alerts.application.ExplainerClient;
import com.fraudplatform.alerts.application.PolicyCitationView;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Resilience4j-guarded REST adapter calling the Python {@code explainer-service}. Returns
 * {@link Optional#empty()} on timeout, HTTP error, or open circuit so alert triage stays resilient.
 */
public class HttpExplainerClient implements ExplainerClient {

    private static final Logger LOG = LoggerFactory.getLogger(HttpExplainerClient.class);

    private final RestClient restClient;
    private final CircuitBreaker breaker;
    private final Clock clock;

    public HttpExplainerClient(String baseUrl, Duration timeout, CircuitBreaker breaker, Clock clock) {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
        this.breaker = breaker;
        this.clock = clock;
    }

    @Override
    public Optional<AlertExplanationView> explain(AlertView alert, String analystContext) {
        try {
            RemoteResponse resp = breaker.executeSupplier(() -> callRemote(alert, analystContext));
            if (resp == null || resp.summary() == null) {
                return Optional.empty();
            }
            List<PolicyCitationView> citations = resp.citations() == null
                    ? List.of()
                    : resp.citations().stream()
                            .map(c -> new PolicyCitationView(c.policyId(), c.title(), c.section(), c.excerpt(), c.score()))
                            .toList();
            return Optional.of(new AlertExplanationView(
                    alert.id(),
                    resp.status(),
                    resp.summary(),
                    resp.recommendedFocus() == null ? "" : resp.recommendedFocus(),
                    citations,
                    resp.confidence(),
                    resp.provider() == null ? "explainer-service" : resp.provider(),
                    resp.promptHash() == null ? "" : resp.promptHash(),
                    resp.guardrails() != null && resp.guardrails().injectionDetected(),
                    resp.guardrails() == null ? 0 : resp.guardrails().piiRedactedCount(),
                    resp.guardrails() == null || resp.guardrails().citationsVerified(),
                    clock.instant()));
        } catch (RuntimeException e) {
            LOG.warn("Explainer service call failed for alert {}: {}", alert.id(), e.getMessage());
            return Optional.empty();
        }
    }

    private RemoteResponse callRemote(AlertView alert, String analystContext) {
        String requestId = MDC.get("requestId");
        RemoteRequest body = new RemoteRequest(
                alert.id().toString(),
                alert.transactionId(),
                alert.accountId(),
                alert.amount().doubleValue(),
                alert.currency(),
                alert.merchantId(),
                alert.merchantCategoryCode(),
                alert.country(),
                alert.channel(),
                alert.ruleScore(),
                alert.riskScore(),
                alert.mlProbability() == null ? null : alert.mlProbability().doubleValue(),
                alert.modelVersion(),
                alert.decision(),
                alert.severity().name(),
                alert.ruleHits().stream()
                        .map(h -> new RemoteRuleHit(h.code(), h.weight(), h.reason()))
                        .toList(),
                alert.mlFeatureContributions().stream()
                        .map(c -> new RemoteFeatureContribution(c.feature(), c.contribution()))
                        .toList(),
                analystContext,
                requestId);

        RestClient.RequestBodySpec spec = restClient.post()
                .uri("/v1/explain")
                .contentType(MediaType.APPLICATION_JSON);
        if (requestId != null && !requestId.isBlank()) {
            spec = spec.header("X-Correlation-Id", requestId);
        }
        return spec.body(body).retrieve().body(RemoteResponse.class);
    }

    record RemoteRuleHit(String code, int weight, String reason) {}

    record RemoteFeatureContribution(String feature, double contribution) {}

    record RemoteRequest(
            String alertId,
            String transactionId,
            String accountId,
            double amount,
            String currency,
            String merchantId,
            String merchantCategoryCode,
            String country,
            String channel,
            int ruleScore,
            int riskScore,
            Double mlProbability,
            String modelVersion,
            String decision,
            String severity,
            List<RemoteRuleHit> ruleHits,
            List<RemoteFeatureContribution> mlFeatureContributions,
            String analystContext,
            String correlationId) {}

    record RemoteCitation(String policyId, String title, String section, String excerpt, double score) {}

    record RemoteGuardrails(boolean injectionDetected, int piiRedactedCount, boolean citationsVerified) {}

    record RemoteResponse(
            String alertId,
            String status,
            String summary,
            String recommendedFocus,
            List<RemoteCitation> citations,
            double confidence,
            String provider,
            String promptHash,
            RemoteGuardrails guardrails) {}
}
