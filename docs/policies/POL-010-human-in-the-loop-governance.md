# POL-010: Human-in-the-Loop Governance & Prompt-Injection Defense

**Policy ID:** POL-010
**Category:** AI Governance & Operational Resilience
**Effective Date:** 2026-01-01
**Owner:** FinGuard Model Risk & AI Governance

## 10.1 Decision Authority
The AI Explainer is strictly an **advisory copilot**. It must never approve, dismiss, close, or mutate the status of any alert. A human analyst or supervisor always makes and signs the final decision with a written rationale.

## 10.2 Prompt-Injection & Abstention Policy
1. Any free-text metadata (`merchantId`, `analystNotes`, external descriptions) is treated as untrusted input, scanned for prompt-injection directives, and stripped of control instructions before entering a prompt.
2. Every factual claim must cite a retrieved policy ID (`[POL-XXX]`). If no policy chunk exceeds the minimum relevance threshold, the explainer must abstain and state that no matching policy was found rather than guessing.
