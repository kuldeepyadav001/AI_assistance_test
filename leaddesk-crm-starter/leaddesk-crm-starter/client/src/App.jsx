import { useCallback, useEffect, useState } from "react";
import { api } from "./api.js";

const emptyForm = { name: "", email: "", company: "", phone: "", source: "Website", status: "New" };
const statuses = ["New", "Contacted", "Qualified", "Converted", "Lost"];
const assignees = ["Asha Sharma", "Rohan Mehta", "Priya Verma"];

function LeadForm({ initial, onSave, onCancel }) {
  const [form, setForm] = useState(initial || emptyForm);
  const [saving, setSaving] = useState(false);
  const change = (event) => setForm({ ...form, [event.target.name]: event.target.value });
  const submit = async (event) => {
    event.preventDefault();
    setSaving(true);
    try { await onSave(form); } finally { setSaving(false); }
  };
  return <form className="lead-form" onSubmit={submit}>
    <div className="form-grid">
      <label>Full name<input name="name" value={form.name} onChange={change} required /></label>
      <label>Email<input name="email" type="email" value={form.email} onChange={change} required /></label>
      <label>Company<input name="company" value={form.company} onChange={change} required /></label>
      <label>Phone<input name="phone" value={form.phone || ""} onChange={change} /></label>
      <label>Source<select name="source" value={form.source} onChange={change}>
        {["Website", "Referral", "LinkedIn", "Event", "Other"].map(x => <option key={x}>{x}</option>)}
      </select></label>
      <label>Status<select name="status" value={form.status} onChange={change}>
        {statuses.map(x => <option key={x}>{x}</option>)}
      </select></label>
    </div>
    <div className="form-actions"><button className="primary" disabled={saving}>{saving ? "Saving..." : "Save lead"}</button><button type="button" className="secondary" onClick={onCancel}>Cancel</button></div>
  </form>;
}

export default function App() {
  const [leads, setLeads] = useState([]);
  const [summary, setSummary] = useState({ total: 0, newLeads: 0, contacted: 0, qualified: 0, converted: 0, lost: 0 });
  const [search, setSearch] = useState("");
  const [editing, setEditing] = useState(null);
  const [showForm, setShowForm] = useState(false);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [leadData, summaryData] = await Promise.all([api.leads(search), api.summary()]);
      setLeads(leadData);
      setSummary(summaryData);
    } catch (err) { setError(err.message); }
    finally { setLoading(false); }
  }, [search]);

  useEffect(() => { refresh(); }, [refresh]);

  const save = async (form) => {
    try {
      if (editing) await api.update(editing._id, form);
      else await api.create(form);
      setEditing(null); setShowForm(false); await refresh();
    } catch (err) { setError(err.message); }
  };

  const remove = async (id) => {
    if (!window.confirm("Delete this lead?")) return;
    try { await api.remove(id); await refresh(); }
    catch (err) { setError(err.message); }
  };

  const changeStatus = async (lead, status) => {
    try { await api.update(lead._id, { status }); await refresh(); }
    catch (err) { setError(err.message); }
  };

  const changeAssignee = async (lead, assignedTo) => {
    try { await api.update(lead._id, { assignedTo }); await refresh(); }
    catch (err) { setError(err.message); }
  };

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">L</span><span>LeadDesk</span></div>
      <div className="nav-label">WORKSPACE</div>
      <div className="nav-item active">▦ <span>Overview</span></div>
      <div className="nav-item">◎ <span>Leads</span></div>
      <div className="nav-item">◷ <span>Activities</span></div>
      <div className="nav-item">⚙ <span>Settings</span></div>
      <div className="sidebar-bottom"><div className="avatar">AD</div><div><strong>Alex Davis</strong><small>Sales Manager</small></div></div>
    </aside>
    <main className="main">
      <header className="topbar"><div><span className="breadcrumb">Workspace /</span> Overview</div><div className="top-right"><span className="online-dot"></span> Demo workspace <div className="avatar small">AD</div></div></header>
      <section className="content">
        <div className="page-heading"><div><p className="eyebrow">SALES WORKSPACE</p><h1>Lead overview</h1><p className="muted">Track, manage, and convert your prospects.</p></div><button className="primary" onClick={() => { setEditing(null); setShowForm(true); }}>＋ Add lead</button></div>
        <div className="stats-grid">
          <Stat title="Total leads" value={summary.total} note="Across all sources" />
          <Stat title="New" value={summary.newLeads} note="Awaiting outreach" />
          <Stat title="Contacted" value={summary.contacted} note="Engagement started" />
          <Stat title="Converted" value={summary.converted} note="Successfully closed" />
        </div>
        {showForm && <section className="panel form-panel"><div className="panel-heading"><h2>{editing ? "Edit lead" : "Create a lead"}</h2></div><LeadForm initial={editing} onSave={save} onCancel={() => { setShowForm(false); setEditing(null); }} /></section>}
        <section className="panel">
          <div className="panel-heading"><div><h2>All leads</h2><p className="muted">A view of prospects in your pipeline.</p></div><div className="search-wrap"><span>⌕</span><input placeholder="Search name, email or company..." value={search} onChange={e => setSearch(e.target.value)} /></div></div>
          {error && <div className="error">{error}</div>}
          {loading ? <div className="empty">Loading leads...</div> : leads.length === 0 ? <div className="empty">No leads found. Try another search or add a lead.</div> :
            <div className="table-wrap"><table><thead><tr><th>CONTACT</th><th>COMPANY</th><th>ASSIGNEE</th><th>SOURCE</th><th>STATUS</th><th>CREATED</th><th>ACTIONS</th></tr></thead>
              <tbody>{leads.map(lead => <tr key={lead._id}>
                <td><div className="contact"><div className="contact-avatar">{lead.name.split(" ").map(n => n[0]).slice(0,2).join("")}</div><div><strong>{lead.name}</strong><small>{lead.email}</small></div></div></td>
                <td>{lead.company}</td>
                <td><select className="assignee-select" aria-label={`Assign ${lead.name}`} value={lead.assignedTo || ""} onChange={e => changeAssignee(lead, e.target.value)}>
                  <option value="" disabled>Unassigned</option>
                  {assignees.map(name => <option key={name} value={name}>{name}</option>)}
                </select></td>
                <td>{lead.source}</td>
                <td><select className={`status-select status-${lead.status.toLowerCase()}`} value={lead.status} onChange={e => changeStatus(lead, e.target.value)}>{statuses.map(s => <option key={s}>{s}</option>)}</select></td>
                <td>{new Date(lead.createdAt).toLocaleDateString()}</td>
                <td><div className="actions"><button onClick={() => { setEditing(lead); setShowForm(true); window.scrollTo({ top: 0, behavior: "smooth" }); }}>Edit</button><button className="danger-text" onClick={() => remove(lead._id)}>Delete</button></div></td>
              </tr>)}</tbody></table></div>}
          <div className="table-footer"><span>Showing {leads.length} lead{leads.length === 1 ? "" : "s"} (maximum 200)</span><span>Updated just now</span></div>
        </section>
      </section>
    </main>
  </div>;
}

function Stat({ title, value, note }) {
  return <div className="stat-card"><div className="stat-top"><span>{title}</span><span className="stat-icon">↗</span></div><strong>{value}</strong><small>{note}</small></div>;
}
