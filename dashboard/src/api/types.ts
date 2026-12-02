// Mirrors the alert-service and scoring-service REST contracts.

export type AlertStatus = 'OPEN' | 'UNDER_REVIEW' | 'CONFIRMED_FRAUD' | 'FALSE_POSITIVE';
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH';

export interface RuleHit {
  code: string;
  weight: number;
  reason: string;
}

export interface FeatureContribution {
  feature: string;
  contribution: number;
}

export interface PolicyCitation {
  policyId: string;
  title: string;
  section: string;
  excerpt: string;
  score: number;
}

export interface AlertExplanation {
  alertId: string;
  status: string;
  summary: string;
  recommendedFocus: string;
  citations: PolicyCitation[];
  confidence: number;
  provider: string;
  promptHash: string;
  injectionDetected: boolean;
  piiRedactedCount: number;
  citationsVerified: boolean;
  generatedAt: string;
}

export interface TamperEvidentAuditRecord {
  id: number;
  actor: string;
  action: string;
  entity: string;
  entityId: string;
  payloadHash: string;
  prevHash: string;
  details: string;
  createdAt: string;
}

export interface Alert {
  id: string;
  transactionId: string;
  accountId: string;
  amount: number;
  currency: string;
  merchantId: string;
  merchantCategoryCode: string;
  country: string;
  channel: string;
  occurredAt: string;
  ruleScore: number;
  riskScore: number;
  mlProbability: number | null;
  modelVersion: string | null;
  decision: string;
  severity: Severity;
  status: AlertStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
  ruleHits: RuleHit[];
  mlFeatureContributions?: FeatureContribution[];
}

export interface AlertFeed {
  items: Alert[];
  nextCursor: string | null;
}

export interface AuditEntry {
  fromStatus: AlertStatus;
  toStatus: AlertStatus;
  actor: string;
  at: string;
  comment?: string | null;
}

export interface AlertDetails {
  alert: Alert;
  history: AuditEntry[];
  explanation?: AlertExplanation | null;
}

export interface AlertStats {
  openBySeverity: Record<Severity, number>;
  underReview: number;
  raised: number;
  confirmedFraud: number;
  falsePositives: number;
  since: string;
}

export interface TransactionHistoryEntry {
  transactionId: string;
  amount: number;
  currency: string;
  merchantId: string;
  merchantCategoryCode: string;
  country: string;
  channel: string;
  occurredAt: string;
  riskScore: number;
  decision: string;
}

export interface AccountRisk {
  accountId: string;
  highRisk: boolean;
  riskScore: number | null;
  reason: string | null;
  flaggedAt: string | null;
}

/** RFC 9457 problem details, as returned by every service. */
export interface Problem {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  current?: Alert;
}

export interface AlertFilters {
  status: AlertStatus;
  severity: Severity | 'ALL';
  minScore?: number;
}

export type AlertChange = { type: 'created' | 'updated'; alert: Alert };
