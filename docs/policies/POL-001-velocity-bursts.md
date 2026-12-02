# POL-001: Transaction Velocity & Card-Bust Controls

**Policy ID:** POL-001
**Category:** Fraud Operations — Velocity Monitoring
**Effective Date:** 2026-01-01
**Owner:** FinGuard Financial Crime Risk Committee

## 1.1 Scope & Trigger Conditions
Velocity controls monitor rapid bursts of transactions originating from a single account within a short rolling window. Under rule `VELOCITY`, more than 5 transactions within 60 seconds on a single account triggers a mandatory velocity alert (`+40` rule score).

## 1.2 Risk Rationale
Automated card-busting scripts and compromised credentials frequently attempt multiple rapid authorizations across merchants before cardholders or issuers can freeze the instrument.

## 1.3 Analyst Review Procedure
1. Inspect the 60-second, 1-hour, and 24-hour transaction counts in the account history panel.
2. Verify whether consecutive authorizations occurred across distinct merchants or Card-Not-Present (CNP) channels.
3. Escalate to `CONFIRMED_FRAUD` when velocity bursts coincide with high-risk MCCs (`POL-004`) or geographic jumps (`POL-003`).
4. Document the velocity pattern and burst window in the mandatory decision rationale before closing the alert.
