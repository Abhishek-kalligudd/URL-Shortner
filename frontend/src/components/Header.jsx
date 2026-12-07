export default function Header({ isHealthy, onRefresh }) {
  return (
    <header className="topbar">
      <div className="brand">
        <div className="brand-icon" aria-hidden="true">
          <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2">
            <path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71" />
            <path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71" />
          </svg>
        </div>
        <div>
          <h1>Shorty</h1>
          <p className="subtitle">URL Shortener &amp; Real-Time Analytics</p>
        </div>
      </div>

      <div className="topbar-actions">
        <span className={`status-pill ${isHealthy === null ? "neutral" : isHealthy ? "online" : "offline"}`}>
          <span className="status-dot" />
          {isHealthy === null ? "Checking" : isHealthy ? "API Live" : "Offline"}
        </span>
        <a href="/swagger-ui.html" target="_blank" rel="noopener noreferrer" className="btn btn-ghost">
          Swagger
        </a>
        <button type="button" className="btn btn-ghost" onClick={onRefresh}>
          Refresh
        </button>
      </div>
    </header>
  );
}
