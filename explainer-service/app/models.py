from __future__ import annotations

from typing import Literal
from pydantic import BaseModel, Field


class RuleHitInput(BaseModel):
    code: str
    weight: int = 0
    reason: str = ""


class FeatureContributionInput(BaseModel):
    feature: str
    contribution: float


class ExplainRequest(BaseModel):
    alertId: str
    transactionId: str
    accountId: str
    amount: float
    currency: str = "USD"
    merchantId: str = ""
    merchantCategoryCode: str = ""
    country: str = ""
    channel: str = ""
    ruleScore: int = 0
    riskScore: int = 0
    mlProbability: float | None = None
    modelVersion: str | None = None
    decision: str = "REVIEW"
    severity: str = "MEDIUM"
    ruleHits: list[RuleHitInput] = Field(default_factory=list)
    mlFeatureContributions: list[FeatureContributionInput] = Field(default_factory=list)
    analystContext: str | None = None
    correlationId: str | None = None


class PolicyCitation(BaseModel):
    policyId: str
    title: str
    section: str
    excerpt: str
    score: float


class GuardrailReport(BaseModel):
    injectionDetected: bool
    matchedPatterns: list[str] = Field(default_factory=list)
    piiRedactedCount: int
    redactedTypes: list[str] = Field(default_factory=list)
    outputTruncated: bool
    citationsVerified: bool


class ExplainResponse(BaseModel):
    alertId: str
    status: Literal["EXPLAINED", "INSUFFICIENT_POLICY_EVIDENCE"]
    summary: str
    recommendedFocus: str
    citations: list[PolicyCitation]
    confidence: float
    provider: str
    promptHash: str
    guardrails: GuardrailReport
    latencyMs: int
