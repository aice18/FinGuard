import { useState } from 'react';
import { useSession } from './auth/SessionContext';
import { AlertDetail } from './components/AlertDetail';
import { AlertQueue } from './components/AlertQueue';
import { KpiBar } from './components/KpiBar';
import { useAlertStream } from './hooks/useAlertStream';

function initialsFor(name: string) {
  return name
    .split(/[.\s_-]+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase())
    .join('');
}

export function App() {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const { newIds, alertsPerMinute, connectionStatus } = useAlertStream();
  const session = useSession();
  const roles = session.roles.filter((role) => role === role.toUpperCase());
  const streamLabel = {
    connecting: 'Connecting to live feed',
    live: 'Live feed connected',
    reconnecting: 'Reconnecting to feed',
  }[connectionStatus];

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="#overview" aria-label="FinGuard home">
          <span className="brand-mark" aria-hidden="true">
            <svg viewBox="0 0 24 24" role="presentation">
              <path d="M12 3.2 19 6v5.1c0 4.7-2.9 8.2-7 9.7-4.1-1.5-7-5-7-9.7V6l7-2.8Z" />
              <path d="m8.7 12 2.1 2.1 4.7-5" />
            </svg>
          </span>
          <span className="brand-copy">
            <strong>FinGuard</strong>
            <small>RISK OPERATIONS</small>
          </span>
        </a>

        <div className="sidebar-label">WORKSPACE</div>
        <nav aria-label="Primary navigation">
          <a className="side-nav-item active" href="#queue" aria-current="page">
            <span className="nav-glyph" aria-hidden="true">
              ▤
            </span>
            <span>Alert review</span>
            <span className="nav-key" aria-hidden="true">
              01
            </span>
          </a>
        </nav>

        <div className="sidebar-spacer" />
        <div className="feed-card">
          <div className="feed-card-heading">
            <span className={`connection-dot ${connectionStatus}`} />
            <strong>{connectionStatus === 'live' ? 'System live' : 'System status'}</strong>
          </div>
          <span className="feed-card-copy">{streamLabel}</span>
          <span className="feed-card-foot">Synthetic data environment</span>
        </div>

        <div className="profile-card">
          <span className="avatar" aria-hidden="true">
            {initialsFor(session.username)}
          </span>
          <span className="profile-copy">
            <strong>{session.username}</strong>
            <small>{roles.join(' · ') || 'Analyst'}</small>
          </span>
          <button type="button" className="sign-out" onClick={session.signOut} aria-label="Sign out">
            ↗
          </button>
        </div>
      </aside>

      <div className="app-main">
        <header className="topbar">
          <div className="breadcrumb">
            <span>FinGuard</span>
            <span className="breadcrumb-divider">/</span>
            <strong>Operations</strong>
          </div>
          <div className="topbar-meta">
            <span className="environment-tag">
              <span className="environment-dot" />
              SYNTHETIC DATA
            </span>
            <span className="topbar-date">Analyst workspace</span>
          </div>
        </header>

        <main className="workspace" id="overview">
          <div className="page-heading">
            <div>
              <span className="eyebrow">FINANCIAL CRIME · LIVE OPERATIONS</span>
              <h1>Alert review</h1>
              <p>Investigate risk signals, review policy evidence, and record a reasoned decision.</p>
            </div>
            <div className={`live-indicator ${connectionStatus}`} role="status" aria-label={streamLabel}>
              <span className="connection-dot" />
              <span>
                {connectionStatus === 'live'
                  ? 'Live monitoring'
                  : connectionStatus === 'connecting'
                    ? 'Connecting'
                    : 'Reconnecting'}
              </span>
              <span className="live-divider" />
              <span>{alertsPerMinute} / min</span>
            </div>
          </div>

          <KpiBar liveAlertsPerMinute={alertsPerMinute} />

          <div className="workbench" id="queue">
            <AlertQueue selectedId={selectedId} onSelect={setSelectedId} newIds={newIds} />
            {selectedId ? (
              <AlertDetail alertId={selectedId} />
            ) : (
              <section className="detail-placeholder" aria-label="Alert details">
                <div className="placeholder-mark" aria-hidden="true">
                  <span />
                  <span />
                  <span />
                </div>
                <span className="eyebrow">INVESTIGATION PANEL</span>
                <h2>Select an alert to begin</h2>
                <p>
                  Review the transaction context, scoring signals, policy evidence and account history in one
                  place.
                </p>
                <span className="keyboard-hint">
                  Use <kbd>↑</kbd> <kbd>↓</kbd> to move through the queue
                </span>
              </section>
            )}
          </div>

          <footer className="workspace-footer">
            <span>FinGuard · Educational fraud-monitoring platform</span>
            <span>All transaction and policy data is synthetic</span>
          </footer>
        </main>
      </div>
    </div>
  );
}
