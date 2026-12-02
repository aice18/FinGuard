# POL-009: Large-Value Thresholds & SAR Escalation

**Policy ID:** POL-009
**Category:** AML Compliance & High-Value Monitoring
**Effective Date:** 2026-01-01
**Owner:** FinGuard AML Compliance Officer

## 9.1 High-Amount Controls
Rule `HIGH_AMOUNT` fires when any single transaction equals or exceeds \$5,000 USD equivalent (converted via configured FX rates). Transactions approaching or exceeding \$10,000 USD trigger enhanced due diligence (EDD) review.

## 9.2 Escalation Matrix
- **Score 40–74 (`REVIEW`):** Triage by Analyst; Supervisor required for terminal closure (`CONFIRMED_FRAUD` or `FALSE_POSITIVE`).
- **Score >= 75 (`DECLINE`):** Mandatory Supervisor review, retention of all supporting rule hits and ML attributions, and SAR assessment when combined with `STRUCTURING` (`POL-002`) or `HIGH_RISK_MCC` (`POL-004`).
