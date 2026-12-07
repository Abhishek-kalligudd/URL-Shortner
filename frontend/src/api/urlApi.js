async function parseErrorMessage(response) {
  let message = `Request failed (${response.status})`;
  try {
    const body = await response.json();
    if (body && body.message) {
      message = body.message;
    }
  } catch {
    // fallback to HTTP status message
  }
  const retryAfter = response.headers.get("Retry-After");
  if (response.status === 429 && retryAfter) {
    message += ` (Retry after ${retryAfter}s)`;
  }
  return message;
}

export async function checkApiHealth() {
  try {
    const res = await fetch("/actuator/health");
    if (!res.ok) return false;
    const data = await res.json();
    return data?.status === "UP";
  } catch {
    return false;
  }
}

export async function createShortUrl(payload) {
  const res = await fetch("/api/urls", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload)
  });
  if (!res.ok) {
    throw new Error(await parseErrorMessage(res));
  }
  return res.json();
}

export async function listShortUrls({ page = 0, size = 10 } = {}) {
  const res = await fetch(`/api/urls?page=${page}&size=${size}&sort=createdAt,desc`);
  if (!res.ok) {
    throw new Error(await parseErrorMessage(res));
  }
  return res.json();
}

export async function getUrlStats(shortCode, days = 7) {
  const res = await fetch(`/api/urls/${encodeURIComponent(shortCode)}/stats?days=${days}`);
  if (!res.ok) {
    throw new Error(await parseErrorMessage(res));
  }
  return res.json();
}

export async function deleteShortUrl(shortCode) {
  const res = await fetch(`/api/urls/${encodeURIComponent(shortCode)}`, {
    method: "DELETE"
  });
  if (!res.ok) {
    throw new Error(await parseErrorMessage(res));
  }
}

export function safeHttpUrl(rawUrl) {
  try {
    const parsed = new URL(rawUrl, window.location.origin);
    if (parsed.protocol === "http:" || parsed.protocol === "https:") {
      return parsed.toString();
    }
  } catch {
    // ignore malformed URL
  }
  return "#";
}

export function formatDateTime(isoString) {
  if (!isoString) return "—";
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString(undefined, {
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit"
  });
}

export function isExpired(expiresAt) {
  if (!expiresAt) return false;
  return new Date(expiresAt).getTime() <= Date.now();
}
