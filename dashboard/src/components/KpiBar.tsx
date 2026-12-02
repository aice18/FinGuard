import { useAlertStats } from '../hooks/alerts';

function Kpi({ label, value, tone }: { label: string; value: number | undefined; tone?: string }) {
  return (
    <div role="group" aria-label={label} className={`kpi ${tone ?? ''}`}>
      <span className="kpi-label">{label}</span>
      <span className="kpi-value">{value ?? '–'}</span>
    </div>
  );
}

export function KpiBar({ liveAlertsPerMinute }: { liveAlertsPerMinute: number }) {
  const { data } = useAlertStats();
  const openCount = data
    ? data.openBySeverity.HIGH + data.openBySeverity.MEDIUM + data.openBySeverity.LOW
    : undefined;

  return (
    <section className="kpi-bar" aria-label="Key metrics">
      <Kpi label="Open alerts" value={openCount} tone="tone-open" />
      <Kpi label="High severity" value={data?.openBySeverity.HIGH} tone="tone-high" />
      <Kpi label="Under review" value={data?.underReview} />
      <Kpi label="Raised · last hour" value={data?.raised} />
      <Kpi label="Confirmed · last hour" value={data?.confirmedFraud} tone="tone-confirmed" />
      <Kpi label="False positives · last hour" value={data?.falsePositives} />
      <Kpi label="Live alerts · per min" value={liveAlertsPerMinute} tone="tone-live" />
    </section>
  );
}
