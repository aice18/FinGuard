import { useState, type KeyboardEvent } from 'react';
import type { AlertFilters, AlertStatus, Severity } from '../api/types';
import { useAlertFeed } from '../hooks/alerts';
import { formatMoney, formatTime, statusLabel } from './format';
import { SeverityBadge } from './SeverityBadge';

interface Props {
  selectedId: string | null;
  onSelect: (id: string) => void;
  newIds?: ReadonlySet<string>;
}

const STATUSES: AlertStatus[] = ['OPEN', 'UNDER_REVIEW', 'CONFIRMED_FRAUD', 'FALSE_POSITIVE'];
const SEVERITIES: (Severity | 'ALL')[] = ['ALL', 'HIGH', 'MEDIUM', 'LOW'];
const MIN_SCORES = [0, 40, 60, 75, 90] as const;

export function AlertQueue({ selectedId, onSelect, newIds = new Set() }: Props) {
  const [filters, setFilters] = useState<AlertFilters>({ status: 'OPEN', severity: 'ALL', minScore: 0 });
  const [search, setSearch] = useState('');
  const feed = useAlertFeed(filters);
  const alerts = feed.data?.pages.flatMap((page) => page.items) ?? [];
  const searchTerm = search.trim().toLowerCase();
  const visibleAlerts = searchTerm
    ? alerts.filter((alert) =>
        [
          alert.transactionId,
          alert.accountId,
          alert.merchantId,
          alert.merchantCategoryCode,
          alert.country,
          ...alert.ruleHits.flatMap((hit) => [hit.code, hit.reason]),
        ]
          .join(' ')
          .toLowerCase()
          .includes(searchTerm),
      )
    : alerts;

  // Keyboard navigation: ↑/↓ move through the queue (listbox pattern, WAI-ARIA APG).
  const onKeyDown = (event: KeyboardEvent) => {
    const index = visibleAlerts.findIndex((a) => a.id === selectedId);
    const next = event.key === 'ArrowDown' ? index + 1 : event.key === 'ArrowUp' ? index - 1 : null;
    const target =
      next === null ? undefined : visibleAlerts[Math.min(visibleAlerts.length - 1, Math.max(0, next))];
    if (target) {
      event.preventDefault();
      onSelect(target.id);
    }
  };

  return (
    <section className="queue" aria-label="Alert queue">
      <div className="queue-heading">
        <div>
          <span className="eyebrow">INCOMING SIGNALS</span>
          <h2>Alert queue</h2>
        </div>
        <span className="queue-count">
          {visibleAlerts.length} <span>shown</span>
        </span>
      </div>

      <label className="search-field">
        <span aria-hidden="true" className="search-icon">
          ⌕
        </span>
        <input
          type="search"
          aria-label="Search alerts"
          placeholder="Search account, merchant, rule…"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
        {search && (
          <button
            type="button"
            className="clear-search"
            onClick={() => setSearch('')}
            aria-label="Clear search"
          >
            ×
          </button>
        )}
      </label>

      <div className="filters">
        <label>
          Status
          <select
            value={filters.status}
            onChange={(e) => setFilters({ ...filters, status: e.target.value as AlertStatus })}
          >
            {STATUSES.map((s) => (
              <option key={s} value={s}>
                {statusLabel[s]}
              </option>
            ))}
          </select>
        </label>
        <label>
          Severity
          <select
            value={filters.severity}
            onChange={(e) => setFilters({ ...filters, severity: e.target.value as Severity | 'ALL' })}
          >
            {SEVERITIES.map((s) => (
              <option key={s} value={s}>
                {s === 'ALL' ? 'All' : s.charAt(0) + s.slice(1).toLowerCase()}
              </option>
            ))}
          </select>
        </label>
        <label>
          Min score
          <select
            value={filters.minScore ?? 0}
            onChange={(e) => setFilters({ ...filters, minScore: Number(e.target.value) })}
          >
            {MIN_SCORES.map((score) => (
              <option key={score} value={score}>
                {score === 0 ? 'Any' : `${score}+`}
              </option>
            ))}
          </select>
        </label>
      </div>

      {feed.isError && <p role="alert">Could not load alerts. Check the service connection and retry.</p>}
      {feed.isSuccess && visibleAlerts.length === 0 && (
        <p className="empty queue-empty">
          {searchTerm
            ? 'No alerts match that search. Try another account, merchant or rule.'
            : 'No alerts match these filters.'}
        </p>
      )}

      <ul
        role="listbox"
        tabIndex={0}
        aria-label="Alerts"
        aria-activedescendant={
          visibleAlerts.some((alert) => alert.id === selectedId) ? (selectedId ?? undefined) : undefined
        }
        onKeyDown={onKeyDown}
      >
        {visibleAlerts.map((alert) => (
          <li
            key={alert.id}
            id={alert.id}
            role="option"
            aria-selected={alert.id === selectedId}
            aria-label={`${alert.severity} alert, ${formatMoney(alert.amount, alert.currency)}, risk score ${alert.riskScore}, account ${alert.accountId}, merchant ${alert.merchantId}, rule ${alert.ruleHits[0]?.code ?? 'model escalation'}`}
            className={`queue-row ${alert.id === selectedId ? 'selected' : ''}`}
            onClick={() => onSelect(alert.id)}
          >
            <div className="queue-row-head">
              <SeverityBadge severity={alert.severity} />
              <span className="amount">{formatMoney(alert.amount, alert.currency)}</span>
              {newIds.has(alert.id) && <span className="badge new">New</span>}
            </div>
            <div className="queue-row-foot">
              <span className="meta">
                {alert.accountId} <span aria-hidden="true">·</span> {alert.merchantId}{' '}
                <span aria-hidden="true">·</span> {alert.country}
              </span>
              <span className="queue-row-score">
                <span>RISK</span>
                <strong className="score">{alert.riskScore}</strong>
              </span>
            </div>
            <span className="queue-rule">
              {alert.ruleHits[0]?.code?.replaceAll('_', ' ') ?? 'MODEL ESCALATION'}
            </span>
            <span className="time">{formatTime(alert.createdAt)}</span>
          </li>
        ))}
      </ul>

      {feed.hasNextPage && (
        <button
          type="button"
          className="load-more"
          onClick={() => void feed.fetchNextPage()}
          disabled={feed.isFetchingNextPage}
        >
          {feed.isFetchingNextPage ? 'Loading alerts…' : 'Load more alerts'}
        </button>
      )}
    </section>
  );
}
