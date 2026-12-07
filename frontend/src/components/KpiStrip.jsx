import { isExpired } from "../api/urlApi";

export default function KpiStrip({ pageData }) {
  const items = Array.isArray(pageData?.content) ? pageData.content : [];
  const totalLinks = pageData?.totalElements ?? 0;
  const pageClicks = items.reduce((sum, item) => sum + (item.totalClicks || 0), 0);
  const activeCount = items.filter((item) => !isExpired(item.expiresAt)).length;

  return (
    <section className="kpi-row">
      <div className="glass-card kpi-card">
        <span className="kpi-label">Total Links</span>
        <strong className="kpi-value">{totalLinks}</strong>
      </div>
      <div className="glass-card kpi-card">
        <span className="kpi-label">Clicks (Page)</span>
        <strong className="kpi-value">{pageClicks}</strong>
      </div>
      <div className="glass-card kpi-card">
        <span className="kpi-label">Active (Page)</span>
        <strong className="kpi-value">{activeCount}</strong>
      </div>
    </section>
  );
}
