const DEFAULT_PAGE_SIZE = 10;

const request = async (path, options = {}) => {
  const { token, headers = {}, ...fetchOptions } = options;
  const response = await fetch(`/api${path}`, {
    ...fetchOptions,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers
    }
  });
  const data = (await response.json().catch(() => ({}))) || {};
  if (!response.ok) {
    const detailEntries = Array.isArray(data.details) ? data.details : [];
    const details = detailEntries.map(detail => `${detail.field}: ${detail.message}`).join(" ");
    const message = data.message || "Request failed.";
    const displayMessage = details
      ? detailEntries.length === 1 && message === detailEntries[0].message
        ? details
        : `${message} ${details}`
      : message;
    const error = new Error(displayMessage);
    error.status = response.status;
    error.code = data.code;
    error.details = data.details;
    throw error;
  }
  return data;
};

export const api = {
  login: (credentials) => request("/auth/login", { method: "POST", body: JSON.stringify(credentials) }),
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
  create: (payload, token) => request("/leads", { method: "POST", body: JSON.stringify(payload), token }),
  addNote: (id, text, token) => request(`/leads/${id}/notes`, { method: "POST", body: JSON.stringify({ text }), token }),
  update: (id, payload, token) => request(`/leads/${id}`, { method: "PATCH", body: JSON.stringify(payload), token }),
  remove: (id, token) => request(`/leads/${id}`, { method: "DELETE", token })
};
