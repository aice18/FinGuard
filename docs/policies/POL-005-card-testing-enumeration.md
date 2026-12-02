# POL-005: Micro-Transaction Card Testing & Enumeration

**Policy ID:** POL-005
**Category:** Fraud Operations — Card Enumeration Defense
**Effective Date:** 2026-01-01
**Owner:** FinGuard Financial Crime Risk Committee

## 5.1 Card-Testing Pattern
Fraudsters validate stolen card credentials (PAN, expiry, CVV) using repeated low-value authorizations (under \$2.00 USD) across charitable, digital-goods, or test merchant endpoints before executing high-value cash-out transactions.

## 5.2 Rule & ML Signals
Rule `CARD_TESTING` triggers when 3 or more sub-\$2.00 transactions occur on an account within 5 minutes. The ML ensemble reinforces this via `log_small_tx_5m` and `card_not_present` features.

## 5.3 Action Protocol
1. Review recent small authorizations in the account's 24h history.
2. If subsequent high-value or high-risk MCC transactions follow micro-probes, confirm fraud immediately and place the account on the high-risk watchlist (`POL-006`).
