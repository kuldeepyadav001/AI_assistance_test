const request = async (path, options = {}) => {
  const response = await fetch(`/api${path}`, {
    headers: { "Content-Type": "application/json", ...(options.headers || {}) },
    ...options
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.message || "Request failed");
  return data;
};
export const api = {
  summary: () => request("/leads/summary"),
  leads: (search = "") => request(`/leads?search=${encodeURIComponent(search)}`),
  create: (payload) => request("/leads", { method: "POST", body: JSON.stringify(payload) }),
  update: (id, payload) => request(`/leads/${id}`, { method: "PATCH", body: JSON.stringify(payload) }),
  remove: (id) => request(`/leads/${id}`, { method: "DELETE" })
};
