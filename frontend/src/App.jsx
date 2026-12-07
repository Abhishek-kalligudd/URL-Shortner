import { useCallback, useEffect, useRef, useState } from "react";
import {
  checkApiHealth,
  deleteShortUrl,
  getUrlStats,
  listShortUrls
} from "./api/urlApi";
import AnalyticsPanel from "./components/AnalyticsPanel";
import CreateUrlForm from "./components/CreateUrlForm";
import Header from "./components/Header";
import KpiStrip from "./components/KpiStrip";
import LinksTable from "./components/LinksTable";

export default function App() {
  const [isHealthy, setIsHealthy] = useState(null);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(10);
  const [pageData, setPageData] = useState(null);
  const [linksLoading, setLinksLoading] = useState(true);
  const [linksError, setLinksError] = useState("");

  const [selectedShortCode, setSelectedShortCode] = useState(null);
  const [statsDays, setStatsDays] = useState(7);
  const [stats, setStats] = useState(null);
  const [statsLoading, setStatsLoading] = useState(false);
  const [statsError, setStatsError] = useState("");

  const [toast, setToast] = useState("");
  const toastTimerRef = useRef(null);

  const showToast = useCallback((message) => {
    setToast(message);
    if (toastTimerRef.current) {
      clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = setTimeout(() => setToast(""), 2400);
  }, []);

  const refreshHealth = useCallback(async () => {
    setIsHealthy(await checkApiHealth());
  }, []);

  const refreshLinks = useCallback(async (targetPage = page, targetSize = size) => {
    setLinksLoading(true);
    setLinksError("");
    try {
      const data = await listShortUrls({ page: targetPage, size: targetSize });
      setPageData(data);
    } catch (err) {
      setLinksError(err.message);
    } finally {
      setLinksLoading(false);
    }
  }, [page, size]);

  const loadStats = useCallback(async (shortCode, days = statsDays) => {
    if (!shortCode) return;
    setSelectedShortCode(shortCode);
    setStatsLoading(true);
    setStatsError("");
    try {
      const data = await getUrlStats(shortCode, days);
      setStats(data);
    } catch (err) {
      setStats(null);
      setStatsError(err.message);
    } finally {
      setStatsLoading(false);
    }
  }, [statsDays]);

  useEffect(() => {
    refreshHealth();
  }, [refreshHealth]);

  useEffect(() => {
    refreshLinks(page, size);
  }, [page, size, refreshLinks]);

  async function handleCopy(text) {
    try {
      await navigator.clipboard.writeText(text);
      showToast("Copied to clipboard");
    } catch {
      showToast("Copy failed — copy manually");
    }
  }

  async function handleDelete(shortCode) {
    if (!window.confirm(`Delete short link /${shortCode}? This cannot be undone.`)) {
      return;
    }
    try {
      await deleteShortUrl(shortCode);
      showToast(`Deleted /${shortCode}`);
      if (selectedShortCode === shortCode) {
        setSelectedShortCode(null);
        setStats(null);
        setStatsError("");
      }
      await refreshLinks(page, size);
    } catch (err) {
      showToast(err.message);
    }
  }

  function handleRedirectFollow(shortCode) {
    setTimeout(() => {
      refreshLinks(page, size);
      if (selectedShortCode === shortCode) {
        loadStats(shortCode, statsDays);
      }
    }, 450);
  }

  return (
    <div className="app-shell">
      <Header
        isHealthy={isHealthy}
        onRefresh={() => {
          refreshHealth();
          refreshLinks(page, size);
          if (selectedShortCode) {
            loadStats(selectedShortCode, statsDays);
          }
        }}
      />

      <main className="main-grid">
        <CreateUrlForm
          onCreated={() => {
            setPage(0);
            refreshLinks(0, size);
          }}
          onCopy={handleCopy}
          onInspect={(code) => loadStats(code, statsDays)}
        />

        <KpiStrip pageData={pageData} />

        <section className="workspace-grid">
          <LinksTable
            pageData={pageData}
            loading={linksLoading}
            error={linksError}
            page={page}
            size={size}
            selectedShortCode={selectedShortCode}
            onPageChange={setPage}
            onSizeChange={(newSize) => {
              setSize(newSize);
              setPage(0);
            }}
            onCopy={handleCopy}
            onSelectStats={(code) => loadStats(code, statsDays)}
            onDelete={handleDelete}
            onRedirectFollow={handleRedirectFollow}
          />

          <AnalyticsPanel
            selectedShortCode={selectedShortCode}
            days={statsDays}
            stats={stats}
            loading={statsLoading}
            error={statsError}
            onDaysChange={(newDays) => {
              setStatsDays(newDays);
              if (selectedShortCode) {
                loadStats(selectedShortCode, newDays);
              }
            }}
          />
        </section>
      </main>

      {toast && (
        <div className="toast" role="status" aria-live="polite">
          {toast}
        </div>
      )}
    </div>
  );
}
