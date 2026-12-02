# POL-004: High-Risk Merchant Category Codes (MCC)

**Policy ID:** POL-004
**Category:** Fraud & AML — Merchant Category Controls
**Effective Date:** 2026-01-01
**Owner:** FinGuard Risk Governance

## 4.1 Designated High-Risk MCCs
FinGuard designates the following ISO-18245 Merchant Category Codes under `HIGH_RISK_MCC`:
- `7995`: Betting, casino gaming, and online gambling
- `6051`: Quasi-cash, non-financial institutions, foreign currency, and cryptocurrency funding
- `4829`: Wire transfers and money orders
- `6211`: Security brokers and dealers

## 4.2 Review & Risk Combination Guidance
A standalone high-risk MCC transaction does not automatically mandate closure, as legitimate customers use gaming and brokerage merchants. However, when `HIGH_RISK_MCC` combines with `HIGH_AMOUNT`, `GEO_VELOCITY`, `STRUCTURING`, or elevated ML risk probability (`POL-007`), analysts must scrutinize funding source velocity and document the commercial justification before any `FALSE_POSITIVE` disposition.
