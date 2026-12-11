import { useCallback, useEffect, useState } from "react";
import { api } from "./api.js";

const emptyForm = { name: "", email: "", company: "", phone: "", source: "Website", status: "New" };
const statuses = ["New", "Contacted", "Qualified", "Converted", "Lost"];
const sources = ["Website", "Referral", "LinkedIn", "Event", "Other"];
const assignees = ["Asha Sharma", "Rohan Mehta", "Priya Verma"];
const PAGE_SIZE = 10;

function LeadForm({ initial, onSave, onCancel, error }) {
  const [form, setForm] = useState(initial || emptyForm);
  const [saving, setSaving] = useState(false);
  const change = (event) => setForm({ ...form, [event.target.name]: event.target.value });
  const submit = async (event) => {
    event.preventDefault();
    setSaving(true);
    try { await onSave(form); } finally { setSaving(false); }
  };
  return <form className="lead-form" onSubmit={submit}>
    {error && <div className="error form-error" role="alert">{error}</div>}
    <div className="form-grid">
      <label>Full name<input name="name" value={form.name} onChange={change} required maxLength="120" /></label>
      <label>Email<input name="email" type="email" value={form.email} onChange={change} required maxLength="254" /></label>
      <label>Company<input name="company" value={form.company} onChange={change} required maxLength="120" /></label>
      <label>Phone<input name="phone" value={form.phone || ""} onChange={change} /></label>
      <label>Source<select name="source" value={form.source} onChange={change}>
        {sources.map(x => <option key={x}>{x}</option>)}
      </select></label>
      <label>Status<select name="status" value={form.status} onChange={change}>
        {statuses.map(x => <option key={x}>{x}</option>)}
      </select></label>
    </div>
    <div className="form-actions"><button className="primary" disabled={saving}>{saving ? "Saving..." : "Save lead"}</button><button type="button" className="secondary" onClick={onCancel}>Cancel</button></div>
  </form>;
}

const formatTimestamp = (value) => {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "Time unavailable" : date.toLocaleString();
};

function LoginForm({ onLogin }) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    setError("");
    setSubmitting(true);
    try {
      await onLogin({ email, password });
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return <main className="login-shell">
    <section className="login-card">
      <div className="brand login-brand"><span className="brand-mark">L</span><span>LeadDesk</span></div>
      <p className="eyebrow">SALES WORKSPACE</p>
      <h1>Sign in</h1>
      <p className="muted login-description">Use your seeded account to manage leads.</p>
      <form className="login-form" onSubmit={submit}>
        <label>Email<input type="email" value={email} onChange={event => setEmail(event.target.value)} autoComplete="username" required /></label>
        <label>Password<input type="password" value={password} onChange={event => setPassword(event.target.value)} autoComplete="current-password" required /></label>
        {error && <div className="error" role="alert">{error}</div>}
        <button className="primary" type="submit" disabled={submitting}>{submitting ? "Signing in..." : "Sign in"}</button>
      </form>
    </section>
  </main>;
}

function NotesDialog({ lead, token, onClose, onSaved }) {
  const [text, setText] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const notes = [...(lead.notes || [])].sort(
    (left, right) => new Date(left.createdAt).getTime() - new Date(right.createdAt).getTime()
  );

  const submit = async (event) => {
    event.preventDefault();
    const noteText = text.trim();
    if (!noteText) {
      setError("Note text is required.");
      return;
    }

    setSaving(true);
    setError("");
    try {
      const updatedLead = await api.addNote(lead._id, noteText, token);
      await onSaved(updatedLead);
      setText("");
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  };

  return <div className="notes-overlay" onClick={onClose}>
    <section className="notes-dialog" role="dialog" aria-modal="true" aria-labelledby="notes-title" onClick={event => event.stopPropagation()}>
      <div className="notes-dialog-header">
        <div><p className="eyebrow">LEAD ACTIVITY</p><h2 id="notes-title">Notes for {lead.name}</h2><p className="muted">{lead.company}</p></div>
        <button className="secondary notes-close" type="button" onClick={onClose}>Close</button>
      </div>
      <div className="notes-list" aria-live="polite">
        {notes.length === 0 ? <p className="notes-empty">No notes yet. Add the first update below.</p> : notes.map((note, index) => (
          <article className="note-item" key={note._id || `${note.createdAt}-${index}`}>
            <div className="note-meta"><strong>Note {index + 1}</strong><time dateTime={note.createdAt || undefined}>{formatTimestamp(note.createdAt)}</time></div>
            <p>{note.text}</p>
          </article>
        ))}
      </div>
      <form className="note-form" onSubmit={submit}>
        <label htmlFor="lead-note-text">Add a note</label>
        <textarea id="lead-note-text" rows="4" maxLength="2000" value={text} onChange={event => setText(event.target.value)} placeholder="Write a follow-up or conversation update..." required />
        {error && <div className="error notes-error" role="alert">{error}</div>}
        <div className="note-form-footer"><span>Notes are shown oldest-first.</span><button className="primary" type="submit" disabled={saving || !text.trim()}>{saving ? "Saving..." : "Add note"}</button></div>
      </form>
    </section>
  </div>;
}

export default function App() {
  const [session, setSession] = useState(null);
  const [leads, setLeads] = useState([]);
  const [summary, setSummary] = useState({ total: 0, newLeads: 0, contacted: 0, qualified: 0, converted: 0, lost: 0, byStatus: [], bySource: [], conversionRate: 0 });
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [sourceFilter, setSourceFilter] = useState("");
  const [page, setPage] = useState(1);
  const [total, setTotal] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [editing, setEditing] = useState(null);
  const [activeNotesLead, setActiveNotesLead] = useState(null);
  const [showForm, setShowForm] = useState(false);
  const [formError, setFormError] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [leadData, summaryData] = await Promise.all([
        api.leads({ search, status: statusFilter, source: sourceFilter, page, limit: PAGE_SIZE }),
        api.summary()
      ]);
      setSummary(summaryData);
      setTotal(leadData.total);
      setTotalPages(leadData.totalPages);

      if ((leadData.totalPages > 0 && page > leadData.totalPages) || (leadData.totalPages === 0 && page > 1)) {
        setPage(leadData.totalPages > 0 ? leadData.totalPages : 1);
        return;
      }
      setLeads(leadData.items);
    } catch (err) { setError(err.message); }
    finally { setLoading(false); }
  }, [search, statusFilter, sourceFilter, page]);

  useEffect(() => { if (session?.token) refresh(); }, [refresh, session]);

  const save = async (form) => {
    const creating = !editing;
    setFormError("");
    try {
      if (editing) await api.update(editing._id, form, session.token);
      else await api.create(form, session.token);
      setEditing(null);
      setShowForm(false);
      if (creating && page !== 1) {
        setPage(1);
        return;
      }
      await refresh();
    } catch (err) { setFormError(err.message); }
  };

  const remove = async (id) => {
    if (!window.confirm("Delete this lead?")) return;
    try {
      await api.remove(id, session.token);
      if (leads.length === 1 && page > 1) setPage(currentPage => currentPage - 1);
      else await refresh();
    } catch (err) { setError(err.message); }
  };

  const changeStatus = async (lead, status) => {
    try { await api.update(lead._id, { status }, session.token); await refresh(); }
    catch (err) { setError(err.message); }
  };

  const changeAssignee = async (lead, assignedTo) => {
    try { await api.update(lead._id, { assignedTo }, session.token); await refresh(); }
    catch (err) { setError(err.message); }
  };

  const handleLogin = async (credentials) => {
    const loggedInSession = await api.login(credentials);
    setSession(loggedInSession);
  };

  const handleLogout = () => {
    setSession(null);
    setActiveNotesLead(null);
    setEditing(null);
    setShowForm(false);
    setError("");
    setFormError("");
  };

  const handleNoteSaved = async (updatedLead) => {
    setActiveNotesLead(updatedLead);
    await refresh();
  };

  const firstResult = total === 0 ? 0 : (page - 1) * PAGE_SIZE + 1;
  const lastResult = Math.min(page * PAGE_SIZE, total);

  if (!session?.token) return <LoginForm onLogin={handleLogin} />;

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">L</span><span>LeadDesk</span></div>
      <div className="nav-label">WORKSPACE</div>
      <div className="nav-item active">▦ <span>Overview</span></div>
      <div className="nav-item">◎ <span>Leads</span></div>
      <div className="nav-item">◷ <span>Activities</span></div>
      <div className="nav-item">⚙ <span>Settings</span></div>
      <div className="sidebar-bottom"><div className="avatar">LD</div><div><strong>{session.user.email}</strong><small>Authenticated user</small></div></div>
    </aside>
    <main className="main">
      <header className="topbar"><div><span className="breadcrumb">Workspace /</span> Overview</div><div className="top-right"><span className="online-dot"></span><span>{session.user.email}</span><button className="secondary sign-out" type="button" onClick={handleLogout}>Sign out</button></div></header>
      <section className="content">
        <div className="page-heading"><div><p className="eyebrow">SALES WORKSPACE</p><h1>Lead overview</h1><p className="muted">Track, manage, and convert your prospects.</p></div><button className="primary" onClick={() => { setEditing(null); setFormError(""); setShowForm(true); }}>＋ Add lead</button></div>
        <div className="stats-grid">
          <Stat title="Total leads" value={summary.total} note="Across all sources" />
          <Stat title="New" value={summary.newLeads} note="Awaiting outreach" />
          <Stat title="Contacted" value={summary.contacted} note="Engagement started" />
          <Stat title="Converted" value={summary.converted} note="Successfully closed" />
          <Stat title="Conversion rate" value={`${Number(summary.conversionRate || 0).toFixed(1)}%`} note="Converted / total leads" />
        </div>
        <div className="analytics-grid">
          <AnalyticsPanel title="Leads by status" groups={summary.byStatus} total={summary.total} />
          <AnalyticsPanel title="Leads by source" groups={summary.bySource} total={summary.total} />
        </div>
        {showForm && <section className="panel form-panel"><div className="panel-heading"><h2>{editing ? "Edit lead" : "Create a lead"}</h2></div><LeadForm initial={editing} error={formError} onSave={save} onCancel={() => { setShowForm(false); setEditing(null); setFormError(""); }} /></section>}
        <section className="panel">
          <div className="panel-heading">
            <div><h2>All leads</h2><p className="muted">Filter and search prospects in your pipeline.</p></div>
            <div className="lead-filters">
              <div className="search-wrap"><span aria-hidden="true">⌕</span><input aria-label="Search leads by name, email or company" placeholder="Search name, email or company..." value={search} onChange={event => { setSearch(event.target.value); setPage(1); }} /></div>
              <select className="filter-select" aria-label="Filter leads by status" value={statusFilter} onChange={event => { setStatusFilter(event.target.value); setPage(1); }}>
                <option value="">All statuses</option>
                {statuses.map(value => <option key={value} value={value}>{value}</option>)}
              </select>
              <select className="filter-select" aria-label="Filter leads by source" value={sourceFilter} onChange={event => { setSourceFilter(event.target.value); setPage(1); }}>
                <option value="">All sources</option>
                {sources.map(value => <option key={value} value={value}>{value}</option>)}
              </select>
            </div>
          </div>
          {error && <div className="error" role="alert">{error}</div>}
          {loading ? <div className="empty">Loading leads...</div> : leads.length === 0 ? <div className="empty">No leads found. Try adjusting your filters or add a lead.</div> :
            <div className="table-wrap"><table><thead><tr><th>CONTACT</th><th>COMPANY</th><th>ASSIGNEE</th><th>SOURCE</th><th>STATUS</th><th>CREATED</th><th>ACTIONS</th></tr></thead>
              <tbody>{leads.map(lead => <tr key={lead._id}>
                <td><div className="contact"><div className="contact-avatar">{lead.name.split(" ").map(n => n[0]).slice(0,2).join("")}</div><div><strong>{lead.name}</strong><small>{lead.email}</small></div></div></td>
                <td>{lead.company}</td>
                <td><select className="assignee-select" aria-label={`Assign ${lead.name}`} value={lead.assignedTo || ""} onChange={event => changeAssignee(lead, event.target.value)}>
                  <option value="" disabled>Unassigned</option>
                  {assignees.map(name => <option key={name} value={name}>{name}</option>)}
                </select></td>
                <td>{lead.source}</td>
                <td><select className={`status-select status-${lead.status.toLowerCase()}`} value={lead.status} onChange={event => changeStatus(lead, event.target.value)}>{statuses.map(value => <option key={value}>{value}</option>)}</select></td>
                <td>{new Date(lead.createdAt).toLocaleDateString()}</td>
                <td><div className="actions"><button type="button" onClick={() => setActiveNotesLead(lead)}>Notes ({lead.notes?.length || 0})</button><button type="button" onClick={() => { setEditing(lead); setFormError(""); setShowForm(true); window.scrollTo({ top: 0, behavior: "smooth" }); }}>Edit</button><button type="button" className="danger-text" onClick={() => remove(lead._id)}>Delete</button></div></td>
              </tr>)}</tbody></table></div>}
          <div className="table-footer">
            <span aria-live="polite">{loading ? "Loading results..." : `Showing ${firstResult}–${lastResult} of ${total} lead${total === 1 ? "" : "s"}`}</span>
            <div className="pagination-controls">
              <button className="secondary" type="button" disabled={loading || page <= 1} onClick={() => setPage(currentPage => Math.max(1, currentPage - 1))}>Previous</button>
              <span className="page-indicator">Page {page} of {Math.max(totalPages, 1)}</span>
              <button className="secondary" type="button" disabled={loading || totalPages === 0 || page >= totalPages} onClick={() => setPage(currentPage => currentPage + 1)}>Next</button>
            </div>
          </div>
        </section>
        {activeNotesLead && <NotesDialog lead={activeNotesLead} token={session.token} onClose={() => setActiveNotesLead(null)} onSaved={handleNoteSaved} />}
      </section>
    </main>
  </div>;
}

function Stat({ title, value, note }) {
  return <div className="stat-card"><div className="stat-top"><span>{title}</span><span className="stat-icon">↗</span></div><strong>{value}</strong><small>{note}</small></div>;
}

function AnalyticsPanel({ title, groups = [], total }) {
  return <section className="panel analytics-panel">
    <div className="panel-heading"><div><h2>{title}</h2><p className="muted">Distribution across all leads.</p></div></div>
    {total === 0 ? <div className="analytics-empty"><strong>No lead data yet</strong><span>Create a lead to see this breakdown.</span></div> :
      <div className="analytics-list">{groups.map(group => {
        const label = group.status || group.source;
        const percentage = Math.min((group.count / total) * 100, 100);
        return <div className="analytics-item" key={label}>
          <div className="analytics-item-heading"><span>{label}</span><strong>{group.count}</strong></div>
          <div className="analytics-track" aria-hidden="true"><span style={{ width: `${percentage}%` }} /></div>
        </div>;
      })}</div>}
  </section>;
}
