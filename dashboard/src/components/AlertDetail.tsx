import { useState } from 'react';
import { ApiError } from '../api/client';
import { canClose, hasRole } from '../auth/session';
import { useSession } from '../auth/SessionContext';
import type { AlertStatus } from '../api/types';
import {
  useAccountHistory,
  useAccountRisk,
  useAlertAuditLog,
  useAlertDetails,
  useExplainAlert,
  useReviewAlert,
} from '../hooks/alerts';
import { formatMoney, formatTime, statusLabel } from './format';
import { SeverityBadge } from './SeverityBadge';

const TERMINAL: readonly AlertStatus[] = ['CONFIRMED_FRAUD', 'FALSE_POSITIVE'];

const ACTIONS: Record<AlertStatus, { label: string; to: AlertStatus; tone?: string }[]> = {
  OPEN: [{ label: 'Start review', to: 'UNDER_REVIEW' }],
  UNDER_REVIEW: [
    { label: 'Confirm fraud', to: 'CONFIRMED_FRAUD', tone: 'danger' },
    { label: 'False positive', to: 'FALSE_POSITIVE' },
    { label: 'Release', to: 'OPEN', tone: 'quiet' },
  ],
  CONFIRMED_FRAUD: [],
  FALSE_POSITIVE: [],
};

/** Maps the three distinct 409s (and anything else) to guidance an analyst can act on. */
function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    switch (error.kind) {
      case 'stale-version':
        return 'Updated by someone else. Showing the latest version.';
      case 'alert-locked':
        return 'This alert is being updated right now. Try again in a moment.';
      case 'invalid-transition':
        return 'That action is no longer allowed for this alert.';
    }
  }
  return 'Something went wrong. Please try again.';
}

function Score({ label, value }: { label: string; value: string }) {
  return (
    <div role="group" aria-label={label} className="score-box">
      <span className="kpi-value">{value}</span>
      <span className="kpi-label">{label}</span>
    </div>
  );
}

export function AlertDetail({ alertId }: { alertId: string }) {
  const details = useAlertDetails(alertId);
  const alert = details.data?.alert;
  const explanation = details.data?.explanation ?? null;
  const history = useAccountHistory(alert?.accountId);
  const risk = useAccountRisk(alert?.accountId);
  const review = useReviewAlert(alertId);
  const explain = useExplainAlert(alertId);
  const session = useSession();
  const canAudit = canClose(session) || hasRole(session, 'ADMIN');
  const auditLog = useAlertAuditLog(alertId, canAudit && Boolean(alert));

  const [comment, setComment] = useState('');
  const [commentError, setCommentError] = useState<string | null>(null);
  const [analystContext, setAnalystContext] = useState('');

  if (details.isError) return <p role="alert">Could not load this alert.</p>;
  if (!alert) return <p className="empty">Loading…</p>;

  const contributions = alert.mlFeatureContributions ?? [];
  const maxContrib = Math.max(1, ...contributions.map((c) => Math.abs(c.contribution)));

  function handleAction(to: AlertStatus, version: number) {
    if (TERMINAL.includes(to) && comment.trim().length === 0) {
      setCommentError('Please enter a decision rationale before closing this alert.');
      return;
    }
    setCommentError(null);
    review.mutate(
      { status: to, version, comment: comment.trim() || undefined },
      {
        onSuccess: () => {
          if (TERMINAL.includes(to)) setComment('');
        },
      },
    );
  }

  return (
    <article className="detail" aria-label="Alert detail">
      <header>
        <div className="detail-hero">
          <div className="detail-hero-copy">
            <span className="eyebrow">TRANSACTION ALERT · {alert.id.slice(0, 8).toUpperCase()}</span>
            <h2>
              {formatMoney(alert.amount, alert.currency)} <SeverityBadge severity={alert.severity} />
            </h2>
            <p className="meta">
              {alert.transactionId} · {alert.accountId} · merchant {alert.merchantId} (MCC{' '}
              {alert.merchantCategoryCode}) · {alert.country} ·{' '}
              {alert.channel.replaceAll('_', ' ').toLowerCase()}
            </p>
          </div>
          <svg
            className="risk-ring"
            viewBox="0 0 48 48"
            role="img"
            aria-label={`Risk score ${alert.riskScore} out of 100`}
          >
            <circle className="risk-ring-track" cx="24" cy="24" r="18" pathLength="100" />
            <circle
              className="risk-ring-value"
              cx="24"
              cy="24"
              r="18"
              pathLength="100"
              strokeDasharray={`${alert.riskScore} 100`}
            />
            <text className="risk-ring-score" x="24" y="23">
              {alert.riskScore}
            </text>
            <text className="risk-ring-label" x="24" y="31">
              RISK
            </text>
          </svg>
        </div>
        <div className="detail-status-row">
          <span className={`badge status status-${alert.status.toLowerCase()}`}>
            {statusLabel[alert.status]}
          </span>
          {risk.data?.highRisk && (
            <span className="badge high-risk">⚠ High-risk account (score {risk.data.riskScore})</span>
          )}
          <span className="detail-updated">Updated {formatTime(alert.updatedAt)}</span>
        </div>
      </header>

      {review.isError && (
        <p role="alert" className="error">
          {errorMessage(review.error)}
        </p>
      )}
      {commentError && (
        <p role="alert" className="error">
          {commentError}
        </p>
      )}

      {alert.status === 'UNDER_REVIEW' && canClose(session) && (
        <div className="rationale-box">
          <label htmlFor="decision-rationale">Decision rationale</label>
          <textarea
            id="decision-rationale"
            rows={2}
            value={comment}
            onChange={(e) => {
              setComment(e.target.value);
              if (commentError) setCommentError(null);
            }}
            placeholder="Required for final disposition: cite evidence or policy check..."
          />
        </div>
      )}

      <div className="actions">
        {ACTIONS[alert.status]
          .filter((action) => !TERMINAL.includes(action.to) || canClose(session))
          .map((action) => (
            <button
              key={action.to}
              type="button"
              className={action.tone}
              disabled={review.isPending}
              onClick={() => handleAction(action.to, alert.version)}
            >
              {action.label}
            </button>
          ))}
      </div>
      {alert.status === 'UNDER_REVIEW' && !canClose(session) && (
        <p className="hint">Confirming fraud or a false positive requires the Supervisor role.</p>
      )}

      <section className="scores" aria-label="Score breakdown">
        <Score label="Risk score" value={String(alert.riskScore)} />
        <Score label="Rule score" value={String(alert.ruleScore)} />
        <Score
          label="ML probability"
          value={alert.mlProbability === null ? 'n/a' : `${Math.round(alert.mlProbability * 100)}%`}
        />
        <Score label="Decision" value={alert.decision} />
      </section>

      <section aria-label="Rule hits">
        <div className="section-heading">
          <h3>Risk signals</h3>
          <span className="section-count">
            {alert.ruleHits.length} rule{alert.ruleHits.length === 1 ? '' : 's'} matched
          </span>
        </div>
        {alert.ruleHits.length > 0 ? (
          <ul className="hits">
            {alert.ruleHits.map((hit) => (
              <li key={hit.code}>
                <code>{hit.code.replaceAll('_', ' ')}</code>
                <span className="weight">+{hit.weight}</span>
                <span>{hit.reason}</span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="hint">
            No deterministic rules fired. This alert was escalated by the behavioral model.
          </p>
        )}
      </section>

      {contributions.length > 0 && (
        <section className="ml-contrib" aria-label="ML feature contributions">
          <h3>ML Ensemble Attributions ({alert.modelVersion ?? 'ensemble-v2'})</h3>
          <ul className="contrib-list">
            {contributions.map((item) => {
              const pct = Math.min(100, Math.round((Math.abs(item.contribution) / maxContrib) * 100));
              const positive = item.contribution >= 0;
              return (
                <li key={item.feature} className="contrib-row">
                  <code>{item.feature}</code>
                  <div className="contrib-track" aria-hidden="true">
                    <div
                      className={`contrib-fill ${positive ? 'pos' : 'neg'}`}
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                  <span className={positive ? 'pos-val' : 'neg-val'}>
                    {positive ? '+' : ''}
                    {item.contribution.toFixed(2)}
                  </span>
                </li>
              );
            })}
          </ul>
        </section>
      )}

      <section className="ai-copilot" aria-label="AI Policy Copilot">
        <div className="copilot-head">
          <div>
            <span className="eyebrow">POLICY-GROUNDED GUIDANCE</span>
            <h3>Policy evidence</h3>
          </div>
          <span className="badge shield">Advisory only</span>
        </div>
        <div className="copilot-controls">
          <input
            type="text"
            aria-label="Analyst context for AI explanation"
            value={analystContext}
            onChange={(e) => setAnalystContext(e.target.value)}
            placeholder="Optional analyst context (redacted before processing)…"
          />
          <button
            type="button"
            disabled={explain.isPending}
            onClick={() =>
              explain.mutate({
                analystContext: analystContext.trim() || undefined,
                forceRefresh: Boolean(explanation),
              })
            }
          >
            {explain.isPending ? 'Explaining…' : explanation ? 'Refresh AI explanation' : 'Explain with AI'}
          </button>
        </div>

        {explain.isError && (
          <p role="alert" className="error">
            Could not generate AI explanation.
          </p>
        )}

        {explanation && (
          <div className="copilot-body">
            <div className="guardrail-badges">
              <span className="badge">Provider: {explanation.provider}</span>
              <span className="badge">PII redacted: {explanation.piiRedactedCount}</span>
              <span className={`badge ${explanation.citationsVerified ? 'ok' : 'warn'}`}>
                {explanation.citationsVerified ? 'Citations verified' : 'Unverified citation stripped'}
              </span>
              {explanation.injectionDetected && (
                <span className="badge warn">Prompt injection neutralized</span>
              )}
            </div>
            <p className="copilot-summary">{explanation.summary}</p>
            {explanation.recommendedFocus && (
              <p className="hint">
                <strong>Recommended focus:</strong> {explanation.recommendedFocus}
              </p>
            )}
            {explanation.citations.length > 0 && (
              <ul className="citations">
                {explanation.citations.map((c) => (
                  <li key={`${c.policyId}-${c.section}`}>
                    <span className="badge policy-chip">{c.policyId}</span> <strong>{c.section}</strong> —{' '}
                    {c.excerpt}
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
      </section>

      <section aria-label="Account history">
        <h3>Recent transactions on {alert.accountId}</h3>
        <table>
          <thead>
            <tr>
              <th scope="col">Transaction</th>
              <th scope="col">Amount</th>
              <th scope="col">Country</th>
              <th scope="col">Score</th>
              <th scope="col">Time</th>
            </tr>
          </thead>
          <tbody>
            {(history.data ?? []).map((tx) => (
              <tr key={tx.transactionId}>
                <td>{tx.transactionId}</td>
                <td>{formatMoney(tx.amount, tx.currency)}</td>
                <td>{tx.country}</td>
                <td>{tx.riskScore}</td>
                <td>{formatTime(tx.occurredAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      {details.data && details.data.history.length > 0 && (
        <section aria-label="Audit trail">
          <h3>Audit trail</h3>
          <ol className="audit">
            {details.data.history.map((entry) => (
              <li key={`${entry.at}-${entry.toStatus}`}>
                {formatTime(entry.at)}: {entry.actor} moved it from {statusLabel[entry.fromStatus]} to{' '}
                {statusLabel[entry.toStatus]}
                {entry.comment ? ` — "${entry.comment}"` : ''}
              </li>
            ))}
          </ol>
        </section>
      )}

      {canAudit && auditLog.data && auditLog.data.length > 0 && (
        <section className="audit-chain" aria-label="Tamper-evident audit log">
          <h3>Tamper-evident audit log</h3>
          <ol className="audit">
            {auditLog.data.map((rec) => (
              <li key={rec.id}>
                <code>{rec.action}</code> by <strong>{rec.actor}</strong> ({formatTime(rec.createdAt)}) ·{' '}
                <code title={rec.payloadHash}>sha256:{rec.payloadHash.slice(0, 12)}</code> · {rec.details}
              </li>
            ))}
          </ol>
        </section>
      )}
    </article>
  );
}
