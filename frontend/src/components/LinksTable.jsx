import { formatDateTime, isExpired, safeHttpUrl } from "../api/urlApi";

export default function LinksTable({
  pageData,
  loading,
  error,
  page,
  size,
  selectedShortCode,
  onPageChange,
  onSizeChange,
  onCopy,
  onSelectStats,
  onDelete,
  onRedirectFollow
}) {
  const items = Array.isArray(pageData?.content) ? pageData.content : [];
  const totalPages = Math.max(1, pageData?.totalPages || 1);

  return (
    <div className="glass-card table-card">
      <div className="card-header">
        <h2>Links</h2>
        <div className="table-controls">
          <label className="inline-label" htmlFor="page-size-select">
            Show
          </label>
          <select
            id="page-size-select"
            className="select-input"
            value={size}
            onChange={(e) => onSizeChange(Number(e.target.value))}
          >
            <option value={10}>10</option>
            <option value={20}>20</option>
            <option value={50}>50</option>
          </select>
        </div>
      </div>

      <div className="table-wrapper">
        <table>
          <thead>
            <tr>
              <th>Short Link</th>
              <th>Destination</th>
              <th>Clicks</th>
              <th>Status</th>
              <th>Created</th>
              <th className="align-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {loading && items.length === 0 ? (
              <tr>
                <td colSpan={6} className="empty-cell">
                  Loading links...
                </td>
              </tr>
            ) : error ? (
              <tr>
                <td colSpan={6} className="empty-cell">
                  {error}
                </td>
              </tr>
            ) : items.length === 0 ? (
              <tr>
                <td colSpan={6} className="empty-cell">
                  No links yet. Paste a URL above to shorten it.
                </td>
              </tr>
            ) : (
              items.map((item) => {
                const expired = isExpired(item.expiresAt);
                return (
                  <tr
                    key={item.shortCode}
                    className={item.shortCode === selectedShortCode ? "selected-row" : ""}
                  >
                    <td>
                      <div className="short-cell">
                        <a
                          href={safeHttpUrl(item.shortUrl)}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="mono-link"
                          onClick={() => onRedirectFollow(item.shortCode)}
                        >
                          /{item.shortCode}
                        </a>
                        <button
                          type="button"
                          className="icon-btn"
                          title="Copy short URL"
                          onClick={() => onCopy(item.shortUrl)}
                        >
                          Copy
                        </button>
                      </div>
                    </td>
                    <td>
                      <a
                        href={safeHttpUrl(item.originalUrl)}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="truncate-link"
                        title={item.originalUrl}
                      >
                        {item.originalUrl}
                      </a>
                    </td>
                    <td className="num-cell">{item.totalClicks ?? 0}</td>
                    <td>
                      {expired ? (
                        <span className="pill pill-danger" title={`Expired ${formatDateTime(item.expiresAt)}`}>
                          Expired
                        </span>
                      ) : item.expiresAt ? (
                        <span className="pill pill-warning" title={`Expires ${formatDateTime(item.expiresAt)}`}>
                          Expiring
                        </span>
                      ) : (
                        <span className="pill pill-success">Active</span>
                      )}
                    </td>
                    <td className="muted nowrap">{formatDateTime(item.createdAt)}</td>
                    <td>
                      <div className="action-group">
                        <button
                          type="button"
                          className="btn btn-small btn-ghost"
                          onClick={() => onSelectStats(item.shortCode)}
                        >
                          Stats
                        </button>
                        <button
                          type="button"
                          className="btn btn-small btn-danger-ghost"
                          onClick={() => onDelete(item.shortCode)}
                        >
                          Delete
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      <div className="pagination-bar">
        <span className="muted small">
          Page {page + 1} of {totalPages}
        </span>
        <div className="pagination-buttons">
          <button
            type="button"
            className="btn btn-small btn-ghost"
            disabled={page <= 0}
            onClick={() => onPageChange(page - 1)}
          >
            Prev
          </button>
          <button
            type="button"
            className="btn btn-small btn-ghost"
            disabled={Boolean(pageData?.last) || page + 1 >= totalPages}
            onClick={() => onPageChange(page + 1)}
          >
            Next
          </button>
        </div>
      </div>
    </div>
  );
}
