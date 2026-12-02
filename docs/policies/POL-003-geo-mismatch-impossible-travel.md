# POL-003: Geographic Mismatch & Impossible Travel

**Policy ID:** POL-003
**Category:** Fraud Operations — Cross-Border & Geo Risk
**Effective Date:** 2026-01-01
**Owner:** FinGuard Financial Crime Risk Committee

## 3.1 Geo-Velocity Control Definition
Rule `GEO_VELOCITY` fires when an account executes a transaction in a country different from its immediately preceding transaction within a 1-hour geo-velocity window (physically impossible travel for card-present activity or abrupt cross-border session hopping).

## 3.2 Investigation Steps
1. Compare the current transaction's ISO-3166 country code against the account's previous transaction country and elapsed time.
2. Distinguish between `CARD_PRESENT` / `ATM` impossible travel (strong credential-cloning indicator) and `CARD_NOT_PRESENT` cross-border e-commerce (verify VPN/proxy or merchant domicile mismatch).
3. If combined with `HIGH_AMOUNT` (`POL-009`) or `HIGH_RISK_MCC` (`POL-004`), prioritize immediate review.
