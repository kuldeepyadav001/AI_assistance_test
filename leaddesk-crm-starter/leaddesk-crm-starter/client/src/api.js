const DEFAULT_PAGE_SIZE = 10;

const request = async (path, options = {}) => {
  const response = await fetch(`/api${path}`, {
    headers: { "Content-Type": "application/json", ...(options.headers || {}) },
    ...options
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    const detailEntries = Array.isArray(data.details) ? data.details : [];
    const details = detailEntries.map(detail => `${detail.field}: ${detail.message}`).join(" ");
    const message = data.message || "Request failed.";
    const displayMessage = details
      ? detailEntries.length === 1 && message === detailEntries[0].message
        ? details
        : `${message} ${details}`
      : message;
    throw new Error(displayMessage);
  }
  return data;
};

export const api = {
  summary: () => request("/leads/summary"),
  leads: ({ search = "", status = "", source = "", page = 1, limit = DEFAULT_PAGE_SIZE } = {}) => {
    const query = new URLSearchParams();
    if (search.trim()) query.set("search", search.trim());
    if (status) query.set("status", status);
    if (source) query.set("source", source);
    query.set("page", String(page));
    query.set("limit", String(limit));
    return request(`/leads?${query.toString()}`);
  },
  create: (payload) => request("/leads", { method: "POST", body: JSON.stringify(payload) }),
  addNote: (id, text) => request(`/leads/${id}/notes`, { method: "POST", body: JSON.stringify({ text }) }),
  update: (id, payload) => request(`/leads/${id}`, { method: "PATCH", body: JSON.stringify(payload) }),
  remove: (id) => request(`/leads/${id}`, { method: "DELETE" })
};
