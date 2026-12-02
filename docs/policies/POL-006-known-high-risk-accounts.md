# POL-006: Known High-Risk Accounts & Watchlist Escalation

**Policy ID:** POL-006
**Category:** Fraud & AML — Repeat Offender Controls
**Effective Date:** 2026-01-01
**Owner:** FinGuard Financial Crime Risk Committee

## 6.1 Watchlist Trigger
Accounts that previously received a `DECLINE` decision within the 24-hour flag window remain tagged in the distributed risk cache. Subsequent transactions trigger rule `KNOWN_HIGH_RISK`.

## 6.2 Analyst Guidance
1. When `KNOWN_HIGH_RISK` fires, verify whether the prior declined transaction was confirmed fraud or an unresolved customer dispute.
2. Repeat activity on a flagged account requires Supervisor sign-off with explicit justification before releasing to `OPEN` or marking `FALSE_POSITIVE`.
