# POL-007: ML Ensemble Anomaly Escalation & Explainability

**Policy ID:** POL-007
**Category:** Model Risk Management (MRM) & AI Governance
**Effective Date:** 2026-01-01
**Owner:** FinGuard Model Risk Committee

## 7.1 Score Blending Policy
FinGuard blends deterministic rule scores with the calibrated `ensemble-v2` (GBDT + L2 Logistic Regression) probability using `final = max(rule, 0.6 * rule + 0.4 * 100 * p)`. Deterministic rules retain floor authority, while the ML ensemble can escalate subtle multi-feature anomalies.

## 7.2 Interpreting ML Feature Contributions
1. Review the top additive feature attributions (`log_amount_usd`, `log_tx_count_1h`, `log_structuring_24h`, `threshold_proximity`, `country_changed`, `log_small_tx_5m`).
2. When an alert is escalated primarily by ML anomaly (`ruleScore < 40` and `riskScore >= 40`), treat it as a latent behavioural pattern and verify the account's 24h transaction history before disposition.
