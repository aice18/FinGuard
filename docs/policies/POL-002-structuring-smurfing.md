# POL-002: Anti-Money Laundering (AML) Structuring & Smurfing

**Policy ID:** POL-002
**Category:** AML Compliance — BSA / FinCEN Structuring
**Effective Date:** 2026-01-01
**Owner:** FinGuard AML Compliance Officer

## 2.1 Definition of Structuring (Smurfing)
Structuring occurs when an actor breaks a large financial transfer into multiple smaller transactions clustered just below the statutory \$10,000 USD reporting threshold (typically 80%–99.9% of the limit, i.e., \$8,000–\$9,999.99 USD equivalent) to evade Currency Transaction Report (CTR) or regulatory threshold detection.

## 2.2 Trigger Conditions
Under rule `STRUCTURING`, 3 or more near-threshold transactions on the same account within a rolling 24-hour window raise a `STRUCTURING` hit (`+35` rule score) and elevate ML features `log_structuring_24h` and `threshold_proximity`.

## 2.3 Mandatory Escalation & SAR Evaluation
1. Analysts must review the aggregate 24-hour dollar volume across all near-threshold events.
2. Never notify or tip off the customer regarding a structuring investigation (strict anti-tipping-off mandate).
3. If the aggregate 24-hour activity exhibits intentional splitting without a documented commercial invoice, escalate to Supervisor review for Suspicious Activity Report (SAR) filing under `POL-009`.
