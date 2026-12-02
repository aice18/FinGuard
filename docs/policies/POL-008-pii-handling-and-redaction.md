# POL-008: PII Handling, Redaction & Data Minimization

**Policy ID:** POL-008
**Category:** Data Privacy & Regulated AI Security
**Effective Date:** 2026-01-01
**Owner:** FinGuard Information Security

## 8.1 Mandatory Pre-LLM Redaction
Before any alert payload or free-text field is forwarded to an external or internal Generative AI model, the guardrail layer must redact:
- Primary Account Numbers (PANs / 13–19 digit card numbers)
- Account identifiers (masked to trailing 4 characters, e.g., `ACC-****1042`)
- Email addresses, phone numbers, SSNs, and IBANs

## 8.2 Audit & Telemetry Hygiene
Application logs and AI model call logs must never record unmasked PII. Every explainer invocation records a SHA-256 prompt hash, policy citations retrieved, and redaction counts in the tamper-evident audit trail.
