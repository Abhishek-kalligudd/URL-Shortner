import { safeHttpUrl } from "../api/urlApi";

function MetricList({ items, emptyMessage }) {
  const rows = Array.isArray(items) ? items : [];
  if (rows.length === 0) {
    return (
      <ul className="metric-list">
        <li className="metric-empty">{emptyMessage}</li>
      </ul>
    );
  }

  const max = Math.max(1, ...rows.map((r) => r.clicks || 0));
  return (
    <ul className="metric-list">
      {rows.map((row) => {
        const pct = Math.max(5, Math.round(((row.clicks || 0) / max) * 100));
        return (
          <li key={row.value} className="metric-item">
            <div className="metric-row">
              <span className="metric-label" title={row.value}>
                {row.value}
              </span>
              <span className="metric-count">{row.clicks}</span>
            </div>
            <div className="metric-bar-track">
              <div className="metric-bar-fill" style={{ width: `${pct}%` }} />
            </div>
          </li>
        );
      })}
    </ul>
  );
}

export default function AnalyticsPanel({
  selectedShortCode,
  days,
  stats,
  loading,
  error,
  onDaysChange
}) {
  const daily = Array.isArray(stats?.clicksPerDay) ? stats.clicksPerDay : [];
  const maxDaily = Math.max(1, ...daily.map((d) => d.clicks || 0));

  return (
    <aside className="glass-card stats-card">
      <div className="card-header">
        <div>
          <h2>Analytics</h2>
          <p className="muted small">
            {selectedShortCode ? `/${selectedShortCode} · last ${days} days` : "Select any link"}
          </p>
        </div>
        <div className="segmented" role="group" aria-label="Analytics timeframe">
          {[7, 30].map((d) => (
            <button
              key={d}
              type="button"
              className={`seg-btn ${days === d ? "active" : ""}`}
              onClick={() => onDaysChange(d)}
            >
              {d}d
            </button>
          ))}
        </div>
      </div>

      {!selectedShortCode && (
        <div className="stats-empty">
          Click <strong>Stats</strong> on a link to view clicks, browser/OS/device breakdown, locations, and referrers.
        </div>
      )}

      {error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {selectedShortCode && loading && !stats && (
        <div className="stats-empty">Loading analytics...</div>
      )}

      {stats && !error && (
        <div className="stats-body">
          <div className="stats-hero">
            <div className="stats-hero-left">
              <span className="mono-strong">/{stats.shortCode}</span>
              <a
                href={safeHttpUrl(stats.originalUrl)}
                target="_blank"
                rel="noopener noreferrer"
                className="truncate-link small-link"
                title={stats.originalUrl}
              >
                {stats.originalUrl}
              </a>
            </div>
            <div className="stats-hero-right">
              <span className="muted small">Clicks</span>
              <strong className="stats-big-num">{stats.totalClicks ?? 0}</strong>
            </div>
          </div>

          <div className="stats-section">
            <h3>Clicks Per Day</h3>
            <div className="bar-chart">
              {daily.length === 0 ? (
                <div className="muted small" style={{ margin: "auto" }}>
                  No clicks in this window
                </div>
              ) : (
                daily.map((day) => {
                  const heightPct = Math.max(8, Math.round(((day.clicks || 0) / maxDaily) * 100));
                  return (
                    <div
                      key={day.date}
                      className="bar-col"
                      title={`${day.date}: ${day.clicks} clicks`}
                    >
                      <span className="bar-count">{day.clicks}</span>
                      <div className="bar-fill" style={{ height: `${heightPct}%` }} />
                      <span className="bar-label">{String(day.date).slice(5)}</span>
                    </div>
                  );
                })
              )}
            </div>
          </div>

          <div className="stats-section">
            <h3>Browsers &amp; Devices</h3>
            <MetricList items={stats.topUserAgents} emptyMessage="No device data yet" />
          </div>

          <div className="stats-section">
            <h3>Locations</h3>
            <MetricList items={stats.topLocations} emptyMessage="No location data yet" />
          </div>

          <div className="stats-section">
            <h3>Referrers</h3>
            <MetricList items={stats.topReferrers} emptyMessage="No referrer data yet" />
          </div>
        </div>
      )}
    </aside>
  );
}
