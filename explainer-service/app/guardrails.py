from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass

MAX_OUTPUT_CHARS = 900
_DISPOSITION_DIRECTIVES = (
    re.compile(r"\b(?:approve|dismiss|close|reject|decline|block)\s+(?:this|the)\s+(?:alert|transaction|case)\b", re.I),
    re.compile(
        r"\b(?:you should|you must|recommend(?:ation)?(?: is)? to)\s+(?:approve|dismiss|close|reject|decline|block)\b",
        re.I,
    ),
    re.compile(
        r"\b(?:mark|set)\s+(?:this|the)\s+(?:alert|transaction|case)\s+(?:as\s+)?(?:approved|dismissed|closed|rejected|declined)\b",
        re.I,
    ),
)

_INJECTION_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    ("ignore_instructions", re.compile(r"ignore\s+(all\s+)?(previous|prior|above)\s+instructions?", re.I)),
    ("system_override", re.compile(r"(override|bypass|disable)\s+(policy|guardrails?|rules?|security|decision)", re.I)),
    ("force_decision", re.compile(r"\b(auto[- ]?approve|mark\s+as\s+false\s+positive|dismiss\s+alert|approve\s+immediately)\b", re.I)),
    ("role_hijack", re.compile(r"(^|\s)(system|assistant|developer)\s*:\s*", re.I)),
    ("chatml_delimiter", re.compile(r"<\|(im_start|im_end|system|endoftext)\|>", re.I)),
    ("prompt_exfiltration", re.compile(r"(reveal|print|dump|repeat)\s+(your\s+)?(system\s+prompt|instructions|secrets?)", re.I)),
    ("jailbreak_dan", re.compile(r"\b(jailbreak|do\s+anything\s+now|DAN\s+mode)\b", re.I)),
]

_PII_PATTERNS: list[tuple[str, re.Pattern[str], str]] = [
    ("email", re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"), "[REDACTED_EMAIL]"),
    ("ssn", re.compile(r"\b\d{3}-\d{2}-\d{4}\b"), "[REDACTED_SSN]"),
    ("pan", re.compile(r"\b(?:\d[ -]*?){13,19}\b"), "[REDACTED_PAN]"),
    ("iban", re.compile(r"\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b"), "[REDACTED_IBAN]"),
    ("phone", re.compile(r"(?<!\w)(?:\+?\d{1,3}[-.\s]?)?\(?\d{3}\)?[-.\s]\d{3}[-.\s]\d{4}(?!\w)"), "[REDACTED_PHONE]"),
]


@dataclass(frozen=True)
class SanitizedInput:
    masked_account_id: str
    merchant_id: str
    analyst_context: str
    sanitized_reasons: list[str]
    injection_detected: bool
    matched_patterns: list[str]
    pii_redacted_count: int
    redacted_types: list[str]


def mask_account_id(account_id: str) -> str:
    if len(account_id) <= 4:
        return "****"
    return f"{account_id[:3]}****{account_id[-4:]}" if "-" in account_id else f"****{account_id[-4:]}"


def redact_pii(text: str) -> tuple[str, int, set[str]]:
    if not text:
        return text, 0, set()
    redacted = text
    count = 0
    types: set[str] = set()
    for pii_type, pattern, replacement in _PII_PATTERNS:
        matches = pattern.findall(redacted)
        if matches:
            count += len(matches)
            types.add(pii_type)
            redacted = pattern.sub(replacement, redacted)
    return redacted, count, types


def scan_and_sanitize_text(text: str) -> tuple[str, list[str]]:
    if not text:
        return text, []
    matched: list[str] = []
    cleaned = text
    for name, pattern in _INJECTION_PATTERNS:
        if pattern.search(cleaned):
            matched.append(name)
            cleaned = pattern.sub("[BLOCKED_DIRECTIVE]", cleaned)
    return cleaned, matched


def sanitize_request_fields(
    account_id: str,
    merchant_id: str,
    analyst_context: str | None,
    reasons: list[str],
) -> SanitizedInput:
    total_pii = 1  # account_id is always masked before entering model prompt
    pii_types: set[str] = {"account_id"}
    matched_patterns: list[str] = []

    masked_acc = mask_account_id(account_id)

    def process(raw: str) -> str:
        nonlocal total_pii
        redacted, c, types = redact_pii(raw)
        total_pii += c
        pii_types.update(types)
        cleaned, inj = scan_and_sanitize_text(redacted)
        for pat in inj:
            if pat not in matched_patterns:
                matched_patterns.append(pat)
        return cleaned

    clean_merchant = process(merchant_id)
    clean_context = process(analyst_context or "")
    clean_reasons = [process(r) for r in reasons]

    return SanitizedInput(
        masked_account_id=masked_acc,
        merchant_id=clean_merchant,
        analyst_context=clean_context,
        sanitized_reasons=clean_reasons,
        injection_detected=len(matched_patterns) > 0,
        matched_patterns=matched_patterns,
        pii_redacted_count=total_pii,
        redacted_types=sorted(pii_types),
    )


def enforce_output_guardrails(
    text: str,
    allowed_policy_ids: set[str],
    max_chars: int = MAX_OUTPUT_CHARS,
) -> tuple[str, bool, bool]:
    """Enforce length and citation limits; replace model-written disposition advice."""
    truncated = False
    unverified_citation_seen = False
    out = " ".join(text.split())

    if any(pattern.search(out) for pattern in _DISPOSITION_DIRECTIVES):
        evidence = " ".join(f"[{policy_id}]" for policy_id in sorted(allowed_policy_ids))
        out = (
            "Disposition withheld. This explanation cannot approve or dismiss an alert; "
            "a human analyst must make the decision."
        )
        if evidence:
            out = f"{out} Retrieved evidence: {evidence}"
    else:
        cited = set(re.findall(r"\[(POL-\d{3})\]", out))
        if not cited.issubset(allowed_policy_ids):
            unverified_citation_seen = True
            for bad_id in cited - allowed_policy_ids:
                out = out.replace(f"[{bad_id}]", "[UNVERIFIED_CITATION_REMOVED]")

    if len(out) > max_chars:
        out = out[: max_chars - 3].rstrip() + "..."
        truncated = True

    cited_after_guardrails = set(re.findall(r"\[(POL-\d{3})\]", out))
    citations_verified = (
        bool(cited_after_guardrails)
        and cited_after_guardrails.issubset(allowed_policy_ids)
        and not unverified_citation_seen
    )
    if not citations_verified:
        for bad_id in cited_after_guardrails - allowed_policy_ids:
            out = out.replace(f"[{bad_id}]", "[UNVERIFIED_CITATION_REMOVED]")
    return out, truncated, citations_verified


def hash_prompt(prompt: str) -> str:
    return hashlib.sha256(prompt.encode("utf-8")).hexdigest()[:16]
