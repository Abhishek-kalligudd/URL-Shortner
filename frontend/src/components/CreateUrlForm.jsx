import { useState } from "react";
import { createShortUrl, safeHttpUrl } from "../api/urlApi";

export default function CreateUrlForm({ onCreated, onCopy, onInspect }) {
  const [originalUrl, setOriginalUrl] = useState("");
  const [customAlias, setCustomAlias] = useState("");
  const [expiresAt, setExpiresAt] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [createdLink, setCreatedLink] = useState(null);

  async function handleSubmit(event) {
    event.preventDefault();
    setError("");
    setCreatedLink(null);

    const payload = { originalUrl: originalUrl.trim() };
    if (customAlias.trim()) {
      payload.customAlias = customAlias.trim();
    }
    if (expiresAt) {
      payload.expiresAt = new Date(expiresAt).toISOString();
    }

    setSubmitting(true);
    try {
      const created = await createShortUrl(payload);
      setCreatedLink(created);
      setOriginalUrl("");
      setCustomAlias("");
      setExpiresAt("");
      onCreated(created);
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="glass-card create-card">
      <form className="create-form" onSubmit={handleSubmit} noValidate>
        <div className="field field-wide">
          <label htmlFor="original-url">Destination URL</label>
          <input
            id="original-url"
            type="url"
            placeholder="https://example.com/your-long-url"
            value={originalUrl}
            onChange={(e) => setOriginalUrl(e.target.value)}
            required
          />
        </div>

        <div className="field">
          <label htmlFor="custom-alias">Custom Alias</label>
          <input
            id="custom-alias"
            type="text"
            placeholder="Optional (4–20 chars)"
            maxLength={20}
            value={customAlias}
            onChange={(e) => setCustomAlias(e.target.value)}
          />
        </div>

        <div className="field">
          <label htmlFor="expires-at">Expires At</label>
          <input
            id="expires-at"
            type="datetime-local"
            value={expiresAt}
            onChange={(e) => setExpiresAt(e.target.value)}
          />
        </div>

        <div className="field field-action">
          <button type="submit" className="btn btn-primary" disabled={submitting}>
            {submitting ? "Creating..." : "Shorten"}
          </button>
        </div>
      </form>

      {error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {createdLink && (
        <div className="alert alert-success" role="status">
          <div className="result-content">
            <span className="muted">Ready:</span>
            <a
              href={safeHttpUrl(createdLink.shortUrl)}
              target="_blank"
              rel="noopener noreferrer"
              className="mono-link"
            >
              {createdLink.shortUrl}
            </a>
          </div>
          <div className="result-actions">
            <button
              type="button"
              className="btn btn-small btn-ghost"
              onClick={() => onCopy(createdLink.shortUrl)}
            >
              Copy
            </button>
            <button
              type="button"
              className="btn btn-small btn-primary"
              onClick={() => onInspect(createdLink.shortCode)}
            >
              Analytics
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
