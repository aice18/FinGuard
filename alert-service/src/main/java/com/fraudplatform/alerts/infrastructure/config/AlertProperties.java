package com.fraudplatform.alerts.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration properties for {@code alert-service}.
 *
 * @param lockTtl           lease for the per-alert Redis lock (≫ p99 of a review request)
 * @param publishTimeout    broker ack timeout for resolution events
 * @param replicationFactor Kafka topic replication factor
 * @param explainer         settings for the RAG + Guardrails explainer client
 */
@ConfigurationProperties("fraud.alerts")
public record AlertProperties(
        @DefaultValue("5s") Duration lockTtl,
        @DefaultValue("5s") Duration publishTimeout,
        @DefaultValue("1") short replicationFactor,
        @DefaultValue Explainer explainer) {

    /** Settings for calling the Python {@code explainer-service}. */
    public record Explainer(
            @DefaultValue("http://localhost:8084") String baseUrl,
            @DefaultValue("3s") Duration timeout) {}
}
