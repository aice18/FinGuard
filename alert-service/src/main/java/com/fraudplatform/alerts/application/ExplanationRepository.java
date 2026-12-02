package com.fraudplatform.alerts.application;

import java.util.Optional;
import java.util.UUID;

/** Outbound port for cached AI explanations. */
public interface ExplanationRepository {

    Optional<AlertExplanationView> findByAlertId(UUID alertId);

    void save(AlertExplanationView explanation);
}
