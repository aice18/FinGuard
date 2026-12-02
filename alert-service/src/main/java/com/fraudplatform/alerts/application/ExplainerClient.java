package com.fraudplatform.alerts.application;

import java.util.Optional;

/** Outbound port to the RAG + Guardrails explainer microservice. */
public interface ExplainerClient {

    Optional<AlertExplanationView> explain(AlertView alert, String analystContext);
}
