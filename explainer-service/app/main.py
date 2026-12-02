from __future__ import annotations

import json
import logging
import os
import time
import uuid
from pathlib import Path

from fastapi import FastAPI, Header, Response

from .guardrails import (
    enforce_output_guardrails,
    hash_prompt,
    sanitize_request_fields,
)
from .llm import ExternalLlmSynthesizer, GroundedLocalSynthesizer
from .models import ExplainRequest, ExplainResponse, GuardrailReport, PolicyCitation
from .rag import HybridPolicyIndex, semantic_embedding_model_name

logging.basicConfig(level=logging.INFO, format="%(message)s")
logger = logging.getLogger("finguard.explainer")


def _resolve_policy_dir() -> Path:
    env_dir = os.getenv("POLICY_DIR")
    if env_dir:
        return Path(env_dir)
    # Works both inside repo (explainer-service/app/main.py -> ../../docs/policies) and Docker (/app/policies)
    candidate = Path(__file__).resolve().parents[2] / "docs" / "policies"
    if candidate.exists():
        return candidate
    docker_candidate = Path(__file__).resolve().parents[1] / "policies"
    return docker_candidate


def _build_retrieval_subqueries(req: ExplainRequest, sanitized_reasons: list[str], sanitized_ctx: str) -> list[str]:
    queries: list[str] = []
    for hit, reason in zip(req.ruleHits, sanitized_reasons):
        queries.append(f"{hit.code} {reason}")
    if req.mlFeatureContributions or (req.mlProbability is not None and not req.ruleHits and req.mlProbability >= 0.4):
        ml_feats = " ".join(c.feature for c in req.mlFeatureContributions[:3])
        queries.append(f"ml ensemble anomaly escalation score blending {ml_feats}".strip())
    if req.riskScore >= 75 and len(queries) < 3:
        queries.append("sar escalation large value thresholds supervisor review")
    if sanitized_ctx:
        queries.append(sanitized_ctx)
    return queries


def create_app(policy_dir: Path | None = None) -> FastAPI:
    app = FastAPI(title="FinGuard Explainer Service", version="1.0.0")
    resolved_dir = policy_dir or _resolve_policy_dir()
    index = HybridPolicyIndex.from_directory(resolved_dir)
    synthesizer = ExternalLlmSynthesizer(GroundedLocalSynthesizer())
    counters = {"requests": 0, "explained": 0, "abstained": 0, "injections_blocked": 0, "pii_redactions": 0}

    @app.get("/health")
    @app.get("/ready")
    def health() -> dict[str, object]:
        return {
            "status": "UP",
            "policyChunks": len(index.chunks),
            "provider": synthesizer.provider_name,
            "embeddingModel": semantic_embedding_model_name() or "deterministic-lexical",
        }

    @app.get("/metrics")
    def metrics() -> dict[str, int]:
        return dict(counters)

    @app.get("/v1/policies")
    def list_policies() -> list[dict[str, str]]:
        seen: dict[str, str] = {}
        for chunk in index.chunks:
            seen.setdefault(chunk.policy_id, chunk.title)
        return [{"policyId": pid, "title": title} for pid, title in sorted(seen.items())]

    @app.post("/v1/explain", response_model=ExplainResponse)
    def explain(
        req: ExplainRequest,
        response: Response,
        x_correlation_id: str | None = Header(default=None),
    ) -> ExplainResponse:
        started = time.perf_counter()
        corr_id = req.correlationId or x_correlation_id or str(uuid.uuid4())
        response.headers["X-Correlation-Id"] = corr_id

        counters["requests"] += 1
        sanitized = sanitize_request_fields(
            account_id=req.accountId,
            merchant_id=req.merchantId,
            analyst_context=req.analystContext,
            reasons=[h.reason for h in req.ruleHits],
        )
        counters["pii_redactions"] += sanitized.pii_redacted_count
        if sanitized.injection_detected:
            counters["injections_blocked"] += 1

        subqueries = _build_retrieval_subqueries(req, sanitized.sanitized_reasons, sanitized.analyst_context)
        retrieved = index.search_multi(subqueries, top_k=4)
        query = " | ".join(subqueries)

        if not retrieved:
            counters["abstained"] += 1
            prompt_h = hash_prompt(f"abstain:{req.alertId}:{query}")
            latency_ms = int((time.perf_counter() - started) * 1000)
            logger.info(
                json.dumps(
                    {
                        "event": "explainer_model_call",
                        "correlationId": corr_id,
                        "alertId": req.alertId,
                        "status": "INSUFFICIENT_POLICY_EVIDENCE",
                        "provider": synthesizer.provider_name,
                        "promptHash": prompt_h,
                        "injectionDetected": sanitized.injection_detected,
                        "piiRedactedCount": sanitized.pii_redacted_count,
                        "citedPolicies": [],
                        "latencyMs": latency_ms,
                    }
                )
            )
            return ExplainResponse(
                alertId=req.alertId,
                status="INSUFFICIENT_POLICY_EVIDENCE",
                summary=(
                    "No relevant FinGuard policy document matched the provided alert signals. "
                    "Escalated for manual human analyst review without speculative explanation."
                ),
                recommendedFocus="Review raw transaction details manually; no policy citation available.",
                citations=[],
                confidence=0.0,
                provider=synthesizer.provider_name,
                promptHash=prompt_h,
                guardrails=GuardrailReport(
                    injectionDetected=sanitized.injection_detected,
                    matchedPatterns=sanitized.matched_patterns,
                    piiRedactedCount=sanitized.pii_redacted_count,
                    redactedTypes=sanitized.redacted_types,
                    outputTruncated=False,
                    citationsVerified=False,
                ),
                latencyMs=latency_ms,
            )

        synthesis = synthesizer.synthesize(req, sanitized, retrieved)
        allowed_ids = {r.chunk.policy_id for r in retrieved}
        clean_summary, summary_truncated, citations_ok = enforce_output_guardrails(
            synthesis.summary, allowed_ids
        )
        clean_focus, focus_truncated, _ = enforce_output_guardrails(
            synthesis.recommended_focus, allowed_ids, max_chars=300
        )
        prompt_h = hash_prompt(synthesis.prompt_text)

        citations = [
            PolicyCitation(
                policyId=r.chunk.policy_id,
                title=r.chunk.title,
                section=r.chunk.section,
                excerpt=r.chunk.text[:220].replace("\n", " "),
                score=r.score,
            )
            for r in retrieved
        ]
        confidence = min(0.99, round(sum(r.score for r in retrieved[:2]) / 2.0, 3))
        latency_ms = int((time.perf_counter() - started) * 1000)
        counters["explained"] += 1

        # Strictly PII-free audit telemetry
        logger.info(
            json.dumps(
                {
                    "event": "explainer_model_call",
                    "correlationId": corr_id,
                    "alertId": req.alertId,
                    "status": "EXPLAINED",
                    "provider": synthesis.provider,
                    "promptHash": prompt_h,
                    "injectionDetected": sanitized.injection_detected,
                    "piiRedactedCount": sanitized.pii_redacted_count,
                    "citedPolicies": sorted(allowed_ids),
                    "latencyMs": latency_ms,
                }
            )
        )

        return ExplainResponse(
            alertId=req.alertId,
            status="EXPLAINED",
            summary=clean_summary,
            recommendedFocus=clean_focus,
            citations=citations,
            confidence=confidence,
            provider=synthesis.provider,
            promptHash=prompt_h,
            guardrails=GuardrailReport(
                injectionDetected=sanitized.injection_detected,
                matchedPatterns=sanitized.matched_patterns,
                piiRedactedCount=sanitized.pii_redacted_count,
                redactedTypes=sanitized.redacted_types,
                outputTruncated=summary_truncated or focus_truncated,
                citationsVerified=citations_ok,
            ),
            latencyMs=latency_ms,
        )

    return app


app = create_app()
