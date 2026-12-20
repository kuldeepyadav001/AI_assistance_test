import { useEffect, useMemo, useState } from 'react';

const DEMO_USERS = {
  requester: { username: 'requester', password: 'requester-demo-only', role: 'REQUESTER' },
  reviewer: { username: 'reviewer', password: 'reviewer-demo-only', role: 'REVIEWER' },
};

const STATUS_LABELS = {
  NEEDS_INFORMATION: 'Needs information',
  ON_HOLD: 'On hold',
  READY_FOR_REVIEW: 'Ready for review',
  APPROVED_FOR_NEXT_STEP: 'Approved for next step',
  RETURNED: 'Returned',
  REJECTED: 'Rejected',
};

const CHECK_LABELS = {
  REQUIRED_FIELDS: 'Required invoice fields',
  DUPLICATE_CHECK: 'Duplicate invoice check',
  LINE_INPUT: 'Invoice line completeness',
  HEADER_TOTALS: 'Invoice totals',
  LINE_ARITHMETIC: 'Line arithmetic',
  VENDOR_REFERENCE: 'Vendor record',
  PO_REFERENCE: 'Purchase order',
  CURRENCY_MATCH: 'Currency match',
  PO_LINE_MATCH: 'PO line match',
  RECEIPT_QUANTITY: 'Received quantity',
  PRICE_TOLERANCE: 'Price variance',
};

async function api(path, { token, headers: customHeaders, ...options } = {}) {
  const headers = new Headers(customHeaders || {});
  const multipartBody = typeof FormData !== 'undefined' && options.body instanceof FormData;
  if (options.body && !multipartBody && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) headers.set('Authorization', `Bearer ${token}`);

  const response = await fetch(path, { ...options, headers });
  const raw = await response.text();
  let data = null;
  if (raw) {
    try {
      data = JSON.parse(raw);
    } catch {
      data = { message: raw };
    }
  }
  if (!response.ok) {
    const message = data?.message || data?.error || `Request failed (${response.status}).`;
    const requestReference = data?.requestId ? ` (Request ID: ${data.requestId})` : '';
    throw new Error(`${message}${requestReference}`);
  }
  return data;
}

function createIdempotencyKey() {
  return globalThis.crypto?.randomUUID?.()
    || `ap-${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`;
}

function money(value, currency = 'INR') {
  const safeCurrency = /^[A-Za-z]{3}$/.test(currency || '') ? currency.toUpperCase() : 'INR';
  const numericValue = Number(value ?? 0);
  try {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: safeCurrency,
      maximumFractionDigits: 2,
      minimumFractionDigits: 2,
    }).format(Number.isFinite(numericValue) ? numericValue : 0);
  } catch {
    return `${safeCurrency} ${Number.isFinite(numericValue) ? numericValue.toFixed(2) : '0.00'}`;
  }
}

function displayDate(value, includeTime = false) {
  if (!value) return '—';
  const parsed = /^\d{4}-\d{2}-\d{2}$/.test(value)
    ? new Date(`${value}T00:00:00`)
    : new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return new Intl.DateTimeFormat('en-IN', includeTime
    ? { dateStyle: 'medium', timeStyle: 'short' }
    : { dateStyle: 'medium' }).format(parsed);
}

function vendorName(vendorId) {
  return {
    'V-100': 'Northstar Office Supply',
    'V-101': 'Cedar Stationery',
    'V-200': 'Archived Vendor',
  }[vendorId] || (vendorId ? `Vendor ${vendorId}` : 'Vendor not provided');
}

function statusLabel(status) {
  return STATUS_LABELS[status] || String(status || 'Unknown').replaceAll('_', ' ').toLowerCase();
}

function actionLabel(action) {
  return {
    SUBMITTED_AND_CHECKED: 'Submitted and checked',
    APPROVE_FOR_NEXT_STEP: 'Approved for next manual step',
    RETURN: 'Returned to requester',
    REJECT: 'Rejected',
    AI_EXPLANATION_GENERATED: 'AI wording added to rule-based explanation',
    AI_EXPLANATION_DISABLED: 'Rule-based explanation recorded without AI wording',
    AI_EXPLANATION_FAILED: 'AI wording failed safely; rule-based explanation retained',
    AI_EXPLANATION_STALE: 'Explanation discarded after case change',
  }[action] || String(action || '').replaceAll('_', ' ').toLowerCase();
}

function explanationRunLabel(status) {
  return {
    GENERATED: 'Qwen wording added',
    DISABLED: 'Rule-based only',
    UNAVAILABLE: 'Rule-based fallback',
    INVALID_OUTPUT: 'Rule-based fallback',
    TOOL_LIMIT_REACHED: 'Rule-based fallback',
    STALE_CASE: 'Stale run discarded',
  }[status] || String(status || 'UNKNOWN').replaceAll('_', ' ');
}

function BrandMark() {
  return (
    <div className="brand-lockup">
      <div className="brand-mark" aria-hidden="true">
        <svg viewBox="0 0 36 36" role="presentation">
          <path d="M5 10.5 18 4l13 6.5v15L18 32 5 25.5z" fill="none" stroke="currentColor" strokeWidth="2.1" />
          <path d="M11 21.8v-7.5l7-3.5 7 3.5v7.5l-7 3.6z" fill="none" stroke="currentColor" strokeWidth="2.1" />
          <path d="m14.5 18.2 2.2 2.1 4.8-5" fill="none" stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" strokeWidth="2.1" />
        </svg>
      </div>
      <div>
        <div className="brand-name">AP Workspace</div>
        <div className="brand-caption">Exception triage</div>
      </div>
    </div>
  );
}

function StatusBadge({ status }) {
  return <span className={`status-badge status-${status || 'unknown'}`}>{statusLabel(status)}</span>;
}

function OutcomeBadge({ outcome }) {
  const label = outcome === 'PASS' ? 'Pass' : outcome === 'ON_HOLD' ? 'Hold' : 'Needs info';
  return <span className={`outcome-badge outcome-${outcome || 'unknown'}`}>{label}</span>;
}

function LoginScreen({ onLogin, busy, error }) {
  const [username, setUsername] = useState(DEMO_USERS.requester.username);
  const [password, setPassword] = useState(DEMO_USERS.requester.password);

  const chooseDemo = (role) => {
    setUsername(DEMO_USERS[role].username);
    setPassword(DEMO_USERS[role].password);
  };

  const submit = (event) => {
    event.preventDefault();
    onLogin(username.trim(), password);
  };

  return (
    <div className="login-shell">
      <div className="login-side">
        <div className="login-side-inner">
          <BrandMark />
          <div className="login-story">
            <span className="eyebrow light-eyebrow">A clearer way to review</span>
            <h1>Exceptions surfaced.<br /><em>Decisions stay human.</em></h1>
            <p>Bring invoice details, deterministic checks, and review history together in one calm workspace.</p>
          </div>
          <div className="login-side-note">
            <span className="mini-shield">✓</span>
            <span>Read-only evidence gathering · no posting or payment actions</span>
          </div>
        </div>
        <div className="login-decoration decoration-one" />
        <div className="login-decoration decoration-two" />
      </div>

      <div className="login-main">
        <div className="login-panel">
          <div className="login-mobile-brand"><BrandMark /></div>
          <span className="eyebrow">SYNTHETIC DEMO ENVIRONMENT</span>
          <h2>Welcome back</h2>
          <p className="login-intro">Sign in to work through a sample invoice case.</p>

          <form className="login-form" onSubmit={submit}>
            <label htmlFor="login-username">Username</label>
            <input id="login-username" autoComplete="username" value={username}
              onChange={(event) => setUsername(event.target.value)} required />
            <label htmlFor="login-password">Password</label>
            <input id="login-password" type="password" autoComplete="current-password" value={password}
              onChange={(event) => setPassword(event.target.value)} required />
            {error && <div className="inline-error" role="alert">{error}</div>}
            <button className="primary-button login-submit" type="submit" disabled={busy}>
              {busy ? 'Signing in…' : 'Sign in'} <span aria-hidden="true">→</span>
            </button>
          </form>

          <div className="demo-divider"><span>Or use a demo account</span></div>
          <div className="demo-account-list">
            <button type="button" className="demo-account" onClick={() => chooseDemo('requester')}>
              <span className="avatar avatar-requester">RQ</span>
              <span className="demo-account-copy"><strong>Requester</strong><small>Submit and track your invoices</small></span>
              <span className="demo-fill">Fill</span>
            </button>
            <button type="button" className="demo-account" onClick={() => chooseDemo('reviewer')}>
              <span className="avatar avatar-reviewer">RV</span>
              <span className="demo-account-copy"><strong>Reviewer</strong><small>Review the full synthetic queue</small></span>
              <span className="demo-fill">Fill</span>
            </button>
          </div>
          <p className="demo-credential-note">Demo passwords are shown in the project README. Never use these defaults outside the sandbox.</p>
        </div>
        <footer className="login-footer">AP Exception Triage · Phase 1 deterministic baseline</footer>
      </div>
    </div>
  );
}

function CaseTable({ cases, onOpen }) {
  if (!cases.length) {
    return (
      <div className="empty-state">
        <div className="empty-icon">▤</div>
        <h3>No cases yet</h3>
        <p>When an invoice is submitted, its checks and review history will appear here.</p>
      </div>
    );
  }

  return (
    <div className="table-scroll">
      <table className="case-table">
        <thead>
          <tr>
            <th>Invoice</th><th>Vendor</th><th>PO number</th><th>Amount</th><th>Status</th><th>Updated</th><th aria-label="Open" />
          </tr>
        </thead>
        <tbody>
          {cases.map((item) => (
            <tr key={item.id}>
              <td>
                <button type="button" className="invoice-open" onClick={() => onOpen(item.id)}>
                  {item.invoice?.invoiceNumber || 'Unnumbered invoice'}
                </button>
                <span className="cell-subtext">{item.id.slice(0, 8)}</span>
              </td>
              <td><span className="vendor-cell">{vendorName(item.invoice?.vendorId)}</span><span className="cell-subtext">{item.invoice?.vendorId || '—'}</span></td>
              <td className="mono-cell">{item.invoice?.purchaseOrderNumber || '—'}</td>
              <td className="amount-cell">{money(item.invoice?.totalAmount, item.invoice?.currencyCode)}</td>
              <td><StatusBadge status={item.status} /></td>
              <td className="date-cell">{displayDate(item.updatedAt, true)}</td>
              <td><button className="row-arrow" type="button" aria-label={`Open ${item.invoice?.invoiceNumber || 'case'}`} onClick={() => onOpen(item.id)}>↗</button></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function CaseList({ cases, isReviewer, loading, error, onNew, onOpen, onRefresh }) {
  const [search, setSearch] = useState('');
  const [filter, setFilter] = useState('ALL');
  const filteredCases = useMemo(() => {
    const query = search.trim().toLowerCase();
    return cases.filter((item) => {
      const matchesFilter = filter === 'ALL' || item.status === filter;
      const haystack = [item.invoice?.invoiceNumber, item.invoice?.vendorId, item.invoice?.purchaseOrderNumber, item.id]
        .filter(Boolean).join(' ').toLowerCase();
      return matchesFilter && (!query || haystack.includes(query));
    });
  }, [cases, filter, search]);

  const readyCount = cases.filter((item) => item.status === 'READY_FOR_REVIEW').length;
  const holdCount = cases.filter((item) => item.status === 'ON_HOLD').length;
  const infoCount = cases.filter((item) => item.status === 'NEEDS_INFORMATION').length;
  const resolvedCount = cases.filter((item) => ['APPROVED_FOR_NEXT_STEP', 'RETURNED', 'REJECTED'].includes(item.status)).length;

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ACCOUNTS PAYABLE / CASES</div>
          <h1>Invoice cases</h1>
          <p>Every submission is checked by fixed rules, then prepared for a person to review.</p>
        </div>
        <div className="heading-actions">
          <button className="quiet-button" onClick={onRefresh} type="button" aria-label="Refresh cases">↻ <span>Refresh</span></button>
          {!isReviewer && <button className="primary-button" onClick={onNew} type="button"><span className="button-plus">＋</span> New invoice</button>}
        </div>
      </div>

      {error && <div className="banner banner-error" role="alert"><strong>Couldn’t load cases.</strong> {error}</div>}

      <section className="metrics-grid" aria-label="Case totals">
        <MetricCard label="Ready for review" value={readyCount} tone="mint" detail="Waiting on a reviewer" symbol="◷" />
        <MetricCard label="On hold" value={holdCount} tone="amber" detail="A rule found an exception" symbol="!" />
        <MetricCard label="Needs information" value={infoCount} tone="blue" detail="Evidence or fields are missing" symbol="…" />
        <MetricCard label="Resolved by reviewer" value={resolvedCount} tone="violet" detail="Next manual step only" symbol="✓" />
      </section>

      <div className="workspace-grid">
        <section className="panel cases-panel">
          <div className="panel-heading case-panel-heading">
            <div>
              <h2>{isReviewer ? 'Review queue' : 'Your submissions'}</h2>
              <p>{cases.length} {cases.length === 1 ? 'case' : 'cases'} · sorted by latest update</p>
            </div>
            <div className="case-tools">
              <label className="search-box">
                <span aria-hidden="true">⌕</span>
                <input aria-label="Search cases" placeholder="Search invoices" value={search} onChange={(event) => setSearch(event.target.value)} />
              </label>
              <select className="filter-select" aria-label="Filter by status" value={filter} onChange={(event) => setFilter(event.target.value)}>
                <option value="ALL">All statuses</option>
                <option value="READY_FOR_REVIEW">Ready for review</option>
                <option value="ON_HOLD">On hold</option>
                <option value="NEEDS_INFORMATION">Needs information</option>
                <option value="APPROVED_FOR_NEXT_STEP">Approved for next step</option>
                <option value="RETURNED">Returned</option>
                <option value="REJECTED">Rejected</option>
              </select>
            </div>
          </div>
          {loading ? <div className="loading-state"><span className="spinner" /> Loading case history…</div>
            : <CaseTable cases={filteredCases} onOpen={onOpen} />}
          {!loading && !error && cases.length > 0 && filteredCases.length === 0 && (
            <div className="filtered-empty">No cases match your search. Try a different invoice number or status.</div>
          )}
        </section>

        <aside className="side-panels">
          <section className="guardrail-card">
            <div className="guardrail-icon">✳</div>
            <div className="eyebrow">THE WORKFLOW</div>
            <h3>Checks are automatic.<br />Decisions aren’t.</h3>
            <p>Matching and arithmetic use deterministic code. A reviewer owns the final decision.</p>
            <div className="guardrail-divider" />
            <div className="guardrail-point"><span className="point-check">✓</span><span>Evidence references stay with each check</span></div>
            <div className="guardrail-point"><span className="point-check">✓</span><span>Every review action is time-stamped</span></div>
            <div className="guardrail-point"><span className="point-check">✓</span><span>No invoice posting or money movement</span></div>
          </section>
          <section className="demo-note-card">
            <div className="note-icon">i</div>
            <div><strong>Synthetic records only</strong><p>Vendor, PO and receipt data are fabricated for this demo. The 1% price tolerance is not company policy.</p></div>
          </section>
        </aside>
      </div>
    </>
  );
}

function MetricCard({ label, value, tone, detail, symbol }) {
  return (
    <article className="metric-card">
      <div className={`metric-symbol metric-${tone}`}>{symbol}</div>
      <div className="metric-value">{value}</div>
      <div className="metric-label">{label}</div>
      <div className="metric-detail">{detail}</div>
    </article>
  );
}

function CaseDetail({ item, loading, error, isReviewer, onBack, onReview, agentStatus, agentStatusError, explanationBusy, explanationError, onExplain, onChat, onExtractPdf }) {
  if (loading) return <div className="detail-loading"><span className="spinner" /> Loading case detail…</div>;
  if (error) return <div className="banner banner-error"><strong>Case unavailable.</strong> {error} <button onClick={onBack} className="inline-link">Back to cases</button></div>;
  if (!item) return null;

  const invoice = item.invoice || {};
  const metadata = item.triageMetadata;
  const tolerance = metadata?.priceTolerance == null ? null : Number(metadata.priceTolerance);
  const tolerancePercent = tolerance != null && Number.isFinite(tolerance) ? `${(tolerance * 100).toFixed(2)}%` : null;
  const isFinal = ['APPROVED_FOR_NEXT_STEP', 'RETURNED', 'REJECTED'].includes(item.status);
  return (
    <>
      <div className="detail-back-row">
        <button type="button" className="back-link" onClick={onBack}><span aria-hidden="true">←</span> All cases</button>
        <span className="case-id">CASE <code>{item.id}</code></span>
      </div>
      <div className="detail-title-row">
        <div>
          <div className="eyebrow">INVOICE EXCEPTION CASE</div>
          <h1>{invoice.invoiceNumber || 'Unnumbered invoice'}</h1>
          <p className="detail-subtitle">{vendorName(invoice.vendorId)} <span className="dot-separator">·</span> Submitted by {item.ownerUsername}</p>
        </div>
        <div className="detail-title-actions">
          <StatusBadge status={item.status} />
          {isReviewer && !isFinal && (
            <div className="review-action-group">
              <button type="button" className="secondary-button" onClick={() => onReview('RETURN')}>Return</button>
              <button type="button" className="danger-outline-button" onClick={() => onReview('REJECT')}>Reject</button>
              {item.status === 'READY_FOR_REVIEW' && <button type="button" className="primary-button" onClick={() => onReview('APPROVE_FOR_NEXT_STEP')}>Approve for next step</button>}
            </div>
          )}
        </div>
      </div>

      {item.status === 'APPROVED_FOR_NEXT_STEP' && (
        <div className="banner banner-success"><strong>Reviewer decision recorded.</strong> This means approved for the next manual step only; nothing was posted or paid.</div>
      )}
      {item.status === 'ON_HOLD' && (
        <div className="banner banner-warning"><strong>Review needed.</strong> One or more deterministic checks found a mismatch or exception.</div>
      )}
      {item.status === 'NEEDS_INFORMATION' && (
        <div className="banner banner-info"><strong>More information needed.</strong> At least one required field or evidence record is missing.</div>
      )}

      <div className="detail-summary-grid">
        <section className="panel invoice-summary-panel">
          <div className="panel-heading"><div><h2>Invoice summary</h2><p>Submitted document fields</p></div><span className="summary-icon">▤</span></div>
          <div className="invoice-total-block"><span>Invoice total</span><strong>{money(invoice.totalAmount, invoice.currencyCode)}</strong><small>{invoice.currencyCode || 'Currency not provided'}</small></div>
          <div className="summary-fields">
            <SummaryField label="Vendor ID" value={invoice.vendorId || 'Not provided'} />
            <SummaryField label="Purchase order" value={invoice.purchaseOrderNumber || 'Not provided'} mono />
            <SummaryField label="Invoice date" value={displayDate(invoice.invoiceDate)} />
            <SummaryField label="Submitted" value={displayDate(item.createdAt, true)} />
            <SummaryField label="Subtotal" value={money(invoice.subtotal, invoice.currencyCode)} />
            <SummaryField label="Tax" value={money(invoice.taxAmount, invoice.currencyCode)} />
          </div>
          <div className="line-items-heading"><strong>Invoice lines</strong><span>{invoice.lines?.length || 0} items</span></div>
          <div className="detail-line-list">
            {(invoice.lines || []).map((line, index) => (
              <div className="detail-line" key={`${line.poLineId || 'line'}-${index}`}>
                <div className="line-initial">{String(index + 1).padStart(2, '0')}</div>
                <div className="line-main"><strong>{line.description || 'Line item'}</strong><span>PO line {line.poLineId || '—'} · Qty {line.quantity ?? '—'} × {money(line.unitPrice, invoice.currencyCode)}</span></div>
                <div className="line-total">{money(line.lineAmount, invoice.currencyCode)}</div>
              </div>
            ))}
          </div>
          <p className="source-footnote"><span>i</span> Values shown as submitted. Checks below explain comparisons against synthetic finance records.</p>
        </section>

        <section className="panel checks-panel">
          <div className="panel-heading"><div><h2>Deterministic checks</h2><p>{item.checks?.length || 0} checks · no LLM used{metadata?.ruleVersion ? ` · ${metadata.ruleVersion}` : ''}</p></div><span className="rule-chip">RULE ENGINE</span></div>
          <div className="checks-list">
            {(item.checks || []).map((check, index) => (
              <article className="check-card" key={`${check.code}-${index}`}>
                <div className={`check-icon check-${check.outcome}`}>{check.outcome === 'PASS' ? '✓' : check.outcome === 'ON_HOLD' ? '!' : '?'}</div>
                <div className="check-copy">
                  <div className="check-title-row"><strong>{CHECK_LABELS[check.code] || check.code?.replaceAll('_', ' ')}</strong><OutcomeBadge outcome={check.outcome} /></div>
                  <p>{check.message}</p>
                  {!!check.evidenceRefs?.length && (
                    <div className="evidence-list" aria-label="Evidence references">
                      {check.evidenceRefs.map((ref) => <span key={ref} className="evidence-chip">{ref}</span>)}
                    </div>
                  )}
                </div>
              </article>
            ))}
            {!item.checks?.length && <p className="empty-checks">No check results are attached to this case.</p>}
          </div>
          <div className="tolerance-footnote"><span>◇</span><span>{metadata
            ? `Recorded evaluation: rule ${metadata.ruleVersion}, catalog ${metadata.catalogVersion}, ${displayDate(metadata.evaluatedAt, true)}. Price tolerance: ${tolerancePercent || 'not recorded'} from ${metadata.priceToleranceSource}. Synthetic demo setting only; not approved company policy.`
            : 'Legacy case: a rule/catalog version snapshot was not recorded. The displayed checks remain historical results, not approved finance policy.'}</span></div>
        </section>
      </div>

      <AgentPanel item={item} status={agentStatus} statusError={agentStatusError}
        busy={explanationBusy} error={explanationError} onExplain={onExplain} />
      <CaseChatPanel key={item.id} item={item} status={agentStatus} statusError={agentStatusError} onChat={onChat} />
      <PdfTextPreviewPanel key={`pdf-${item.id}`} item={item} onExtractPdf={onExtractPdf} />

      <section className="panel timeline-panel">
        <div className="panel-heading"><div><h2>Case history</h2><p>Time-stamped events and reviewer decisions</p></div><span className="history-count">{item.events?.length || 0} events</span></div>
        <div className="timeline-list">
          {(item.events || []).map((event, index) => (
            <div className="timeline-item" key={`${event.at}-${index}`}>
              <div className={`timeline-marker ${index === (item.events?.length || 0) - 1 ? 'timeline-marker-current' : ''}`}>{index === 0 ? '＋' : '✓'}</div>
              <div className="timeline-copy"><strong>{actionLabel(event.action)}</strong><span>{event.actor} <span className="dot-separator">·</span> {displayDate(event.at, true)}</span>{event.reason && <p className="event-reason">“{event.reason}”</p>}</div>
              {index === 0 && <span className="event-tag">CASE CREATED</span>}
            </div>
          ))}
          {!item.events?.length && <p className="empty-checks">No history events are available.</p>}
        </div>
      </section>
    </>
  );
}

function AgentPanel({ item, status, statusError, busy, error, onExplain }) {
  const runs = [...(item.agentRuns || [])].reverse();
  const enabled = Boolean(status?.enabled);
  const statusLabel = status
    ? (enabled ? 'OPTIONAL QWEN AVAILABLE' : 'RULE-BASED MODE')
    : statusError ? 'STATUS UNKNOWN' : 'CHECKING STATUS';
  return (
    <section className="panel agent-panel">
      <div className="panel-heading">
        <div><h2>Case explanation</h2><p>The backend generates a rule-based explanation from recorded checks. Qwen may add short wording; it cannot change status, next step, evidence, or reviewer decisions.</p></div>
        <span className={`agent-status-chip ${status ? (enabled ? 'agent-enabled' : 'agent-disabled') : 'agent-unknown'}`}>
          {statusLabel}
        </span>
      </div>
      <div className="agent-panel-controls">
        <div className="agent-config-copy">
          {status ? <>
            <strong>{status.model}</strong>
            <span>{enabled ? 'Qwen can optionally rephrase the recorded checks. If it or a read-only lookup fails, the deterministic explanation remains available.' : 'Qwen is not active. You can still generate and save the rule-based explanation from the recorded checks.'}</span>
            <small>{status.provider} · {enabled
              ? `Up to ${status.maxModelCalls} model calls · up to ${status.maxToolCalls} read calls / ${status.maxToolRounds} rounds for exceptions · clean matches skip lookups · ${status.timeoutSeconds}s timeout`
              : 'Rule-based only for this run · no model or finance lookup calls'}</small>
          </> : <span>{statusError || 'Checking local AI configuration…'}</span>}
        </div>
        <button type="button" className="secondary-button" onClick={() => onExplain(item.id)} disabled={busy}>
          {busy ? 'Generating…' : enabled ? 'Generate explanation' : status ? 'Generate rule-based explanation' : 'Generate explanation'}
        </button>
      </div>
      {statusError && <div className="inline-error agent-inline-error" role="alert">Could not load AI status: {statusError}. Rule-based explanation requests may still work.</div>}
      {error && <div className="inline-error agent-inline-error" role="alert">{error}</div>}
      <div className="agent-runs" aria-live="polite">
        {runs.length ? runs.map((run, index) => (
          <article className="agent-run-card" key={`${run.at}-${index}`}>
            <div className="agent-run-heading">
              <strong>{explanationRunLabel(run.status)}</strong>
              <span>{displayDate(run.at, true)}</span>
            </div>
            <div className="agent-run-meta">{run.provider} · {run.model} · {run.modelCalls} model calls · {run.toolCalls} read calls</div>
            {run.deterministicSummary && <div className="agent-run-summary">
              <strong>Rule-based explanation</strong><p>{run.deterministicSummary}</p>
            </div>}
            {run.summary && <div className="agent-run-ai-summary">
              <strong>Optional Qwen wording</strong><p>{run.summary}</p>
            </div>}
            {run.failureMessage && <p className="agent-run-failure">{run.failureMessage}</p>}
            {!!run.evidenceRefs?.length && <div className="evidence-list" aria-label="Backend evidence references">
              {run.evidenceRefs.map((ref) => <span key={ref} className="evidence-chip">{ref}</span>)}
            </div>}
            {!!run.uncertainties?.length && <ul className="agent-uncertainties">
              {run.uncertainties.map((uncertainty, itemIndex) => <li key={`${itemIndex}-${uncertainty}`}>{uncertainty}</li>)}
            </ul>}
            {!!run.toolTrace?.length && <div className="agent-tool-trace">
              {run.toolTrace.map((trace, traceIndex) => (
                <div className="agent-tool-row" key={`${trace.toolName}-${traceIndex}`}>
                  <code>{trace.toolName}</code><span>{String(trace.status).replaceAll('_', ' ')}</span><small>{trace.elapsedMillis} ms</small>
                </div>
              ))}
            </div>}
          </article>
        )) : <p className="agent-empty">No explanation runs recorded. Request one to create a rule-based summary; it works without Qwen and remains available if optional wording or a lookup fails.</p>}
      </div>
    </section>
  );
}

function CaseChatPanel({ item, status, statusError, onChat }) {
  const [question, setQuestion] = useState('');
  const [messages, setMessages] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const enabled = Boolean(status?.enabled);

  const submit = async (event) => {
    event.preventDefault();
    const trimmed = question.trim();
    if (!trimmed || busy || !enabled) return;
    setMessages((previous) => [...previous, { role: 'user', text: trimmed }]);
    setQuestion('');
    setBusy(true);
    setError('');
    try {
      const response = await onChat(item.id, trimmed);
      setMessages((previous) => [...previous, { role: 'assistant', response }]);
    } catch (chatError) {
      setError(chatError.message || 'The case chat could not complete.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="panel case-chat-panel">
      <div className="panel-heading">
        <div><h2>Case-scoped policy chat</h2><p>Ask about this case or the demo AP guide. Replies are read-only.</p></div>
        <span className={`agent-status-chip ${enabled ? 'agent-enabled' : 'agent-disabled'}`}>{enabled ? 'QWEN ENABLED' : 'AI NOT ACTIVE'}</span>
      </div>
      <div className="chat-safety-note">Responses are read-only and must cite case evidence or the versioned synthetic guide. They cannot approve, post, pay, or email.</div>
      {!enabled && <div className="chat-disabled-note" role="status">{statusError || 'Qwen is not active for this run. You can still review the deterministic checks; restart with the Qwen launcher to retry.'}</div>}
      <div className="chat-transcript" aria-live="polite">
        {messages.map((message, index) => (
          <article className={`chat-message chat-${message.role}`} key={`${message.role}-${index}`}>
            <span className="chat-speaker">{message.role === 'user' ? 'YOU' : 'CASE ASSISTANT'}</span>
            {message.role === 'user' ? <p>{message.text}</p> : <>
              <p>{message.response.answer}</p>
              {!!message.response.policySources?.length && <div className="chat-source-list">
                {message.response.policySources.map((source) => (
                  <div className="chat-source" key={source.reference}>
                    <strong>{source.reference}</strong><span>{source.title} · {source.section}</span>
                    <small>{source.sourceVersion} · effective {source.effectiveDate}{source.validThrough ? ` · valid through ${source.validThrough}` : ''}</small>
                  </div>
                ))}
              </div>}
              {!!message.response.caseEvidenceRefs?.length && <div className="evidence-list" aria-label="Case evidence citations">
                {message.response.caseEvidenceRefs.map((ref) => <span key={ref} className="evidence-chip">{ref}</span>)}
              </div>}
              {!!message.response.uncertainties?.length && <ul className="agent-uncertainties">
                {message.response.uncertainties.map((uncertainty, uncertaintyIndex) => <li key={`${uncertaintyIndex}-${uncertainty}`}>{uncertainty}</li>)}
              </ul>}
              <span className={`chat-result-label chat-result-${String(message.response.status || '').toLowerCase()}`}>
                {String(message.response.status || 'RESPONSE').replaceAll('_', ' ')}
              </span>
            </>}
          </article>
        ))}
        {!messages.length && <p className="chat-empty">Try: “Why is this invoice on hold?” or “Which receipt evidence is missing?”</p>}
      </div>
      {error && <div className="inline-error agent-inline-error" role="alert">{error}</div>}
      <form className="chat-composer" onSubmit={submit}>
        <label className="visually-hidden" htmlFor={`case-chat-${item.id}`}>Ask about this case</label>
        <textarea id={`case-chat-${item.id}`} maxLength={500} rows={2} value={question}
          onChange={(event) => setQuestion(event.target.value)} placeholder="Ask about this case or the synthetic AP guide…" disabled={!enabled || busy} />
        <div className="chat-composer-footer"><span>{question.length}/500</span>
          <button type="submit" className="primary-button" disabled={!enabled || busy || !question.trim()}>{busy ? 'Thinking…' : 'Ask'} <span aria-hidden="true">→</span></button>
        </div>
      </form>
    </section>
  );
}

function PdfTextPreviewPanel({ item, onExtractPdf }) {
  const [file, setFile] = useState(null);
  const [result, setResult] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const chooseFile = (event) => {
    const selected = event.target.files?.[0] || null;
    setResult(null);
    setError('');
    if (selected && selected.size > 2_000_000) {
      setFile(null);
      setError('This demo accepts PDF files up to 2,000,000 bytes.');
      event.target.value = '';
      return;
    }
    setFile(selected);
  };

  const submit = async (event) => {
    event.preventDefault();
    if (!file || busy) return;
    setBusy(true);
    setError('');
    setResult(null);
    try {
      const formData = new FormData();
      formData.append('file', file);
      setResult(await onExtractPdf(item.id, formData));
    } catch (extractError) {
      setError(extractError.message || 'The PDF could not be extracted.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="panel pdf-preview-panel">
      <div className="panel-heading">
        <div><h2>Synthetic text-PDF preview</h2><p>Human inspection only · no OCR · does not become case evidence</p></div>
        <span className="pdf-preview-chip">PREVIEW ONLY</span>
      </div>
      <div className="pdf-safety-note">Use synthetic sample PDFs only. Up to 2 MB, five pages, and 25,000 extracted characters. Text is treated as untrusted, never sent to chat or stored, and cannot alter checks or case status.</div>
      <form className="pdf-upload-form" onSubmit={submit}>
        <label className="pdf-file-picker" htmlFor={`pdf-file-${item.id}`}>
          <span aria-hidden="true">↥</span><span>{file ? file.name : 'Choose a small PDF file'}</span>
          <small>{file ? `${Math.max(1, Math.round(file.size / 1024))} KB` : 'Text-based PDF only · maximum 2 MB'}</small>
        </label>
        <input id={`pdf-file-${item.id}`} type="file" accept=".pdf,application/pdf" onChange={chooseFile} disabled={busy} />
        <button type="submit" className="secondary-button pdf-extract-button" disabled={!file || busy}>
          {busy ? 'Extracting…' : 'Preview text'}
        </button>
      </form>
      {error && <div className="inline-error pdf-inline-error" role="alert">{error}</div>}
      {result && <div className="pdf-extraction-result" aria-live="polite">
        <div className="pdf-result-heading"><strong>Text extracted for this preview</strong><span>{result.pageCount} pages · {result.extractedCharacters.toLocaleString()} characters</span></div>
        <p>{result.notice}</p>
        <pre>{result.text}</pre>
      </div>}
    </section>
  );
}

function SummaryField({ label, value, mono = false }) {
  return <div className="summary-field"><span>{label}</span><strong className={mono ? 'mono-cell' : ''}>{value}</strong></div>;
}

function lineAmount(line) {
  const quantity = Number(line.quantity || 0);
  const unitPrice = Number(line.unitPrice || 0);
  const amount = quantity * unitPrice;
  return Number.isFinite(amount) ? amount.toFixed(2) : '0.00';
}

const SAMPLE_INVOICES = {
  clean: {
    invoiceNumber: 'SYN-2026-001', vendorId: 'V-100', purchaseOrderNumber: 'PO-1001',
    invoiceDate: '2026-12-01', currencyCode: 'INR', taxAmount: '180.00',
    lines: [{ poLineId: 'LINE-1', description: 'Printer paper', quantity: '10', unitPrice: '100.00' }],
  },
  missingReceipt: {
    invoiceNumber: 'SYN-2026-003', vendorId: 'V-100', purchaseOrderNumber: 'PO-1003',
    invoiceDate: '2026-12-01', currencyCode: 'INR', taxAmount: '18.00',
    lines: [{ poLineId: 'LINE-3', description: 'Toner cartridge', quantity: '1', unitPrice: '100.00' }],
  },
  priceHold: {
    invoiceNumber: 'SYN-2026-004', vendorId: 'V-100', purchaseOrderNumber: 'PO-1001',
    invoiceDate: '2026-12-01', currencyCode: 'INR', taxAmount: '182.70',
    lines: [{ poLineId: 'LINE-1', description: 'Printer paper', quantity: '10', unitPrice: '101.50' }],
  },
  missingVendor: {
    invoiceNumber: 'SYN-2026-005', vendorId: 'V-999', purchaseOrderNumber: 'PO-404',
    invoiceDate: '2026-12-01', currencyCode: 'INR', taxAmount: '18.00',
    lines: [{ poLineId: 'LINE-404', description: 'Unlisted supply', quantity: '1', unitPrice: '100.00' }],
  },
};

function InvoiceForm({ onCancel, onCreate }) {
  const [form, setForm] = useState(SAMPLE_INVOICES.clean);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [submissionAttempt, setSubmissionAttempt] = useState({ signature: '', idempotencyKey: '' });
  const lines = form.lines;
  const subtotal = lines.reduce((sum, line) => sum + Number(lineAmount(line)), 0).toFixed(2);
  const total = (Number(subtotal) + Number(form.taxAmount || 0)).toFixed(2);

  const update = (key, value) => setForm((previous) => ({ ...previous, [key]: value }));
  const updateLine = (index, key, value) => setForm((previous) => ({
    ...previous,
    lines: previous.lines.map((line, lineIndex) => lineIndex === index ? { ...line, [key]: value } : line),
  }));
  const loadSample = (name) => {
    setForm({ ...SAMPLE_INVOICES[name], lines: SAMPLE_INVOICES[name].lines.map((line) => ({ ...line })) });
    setError('');
  };

  const submit = async (event) => {
    event.preventDefault();
    setSubmitting(true);
    setError('');
    const payload = {
      invoiceNumber: form.invoiceNumber.trim(),
      vendorId: form.vendorId.trim(),
      purchaseOrderNumber: form.purchaseOrderNumber.trim(),
      invoiceDate: form.invoiceDate,
      currencyCode: form.currencyCode,
      lines: lines.map((line) => ({
        poLineId: line.poLineId.trim(),
        description: line.description.trim(),
        quantity: line.quantity,
        unitPrice: line.unitPrice,
        lineAmount: lineAmount(line),
      })),
      subtotal,
      taxAmount: Number(form.taxAmount || 0).toFixed(2),
      totalAmount: total,
    };
    const signature = JSON.stringify(payload);
    const idempotencyKey = submissionAttempt.signature === signature && submissionAttempt.idempotencyKey
      ? submissionAttempt.idempotencyKey
      : createIdempotencyKey();
    setSubmissionAttempt({ signature, idempotencyKey });
    try {
      await onCreate(payload, idempotencyKey);
    } catch (submitError) {
      setError(submitError.message || 'The invoice could not be submitted.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <>
      <div className="detail-back-row"><button type="button" className="back-link" onClick={onCancel}><span aria-hidden="true">←</span> All cases</button><span className="case-id">NEW REQUEST</span></div>
      <div className="page-heading intake-heading">
        <div><div className="eyebrow">ACCOUNTS PAYABLE / INTAKE</div><h1>Submit an invoice</h1><p>Enter synthetic invoice details to run the deterministic checks.</p></div>
        <span className="intake-label"><span className="intake-dot" /> SANDBOX ONLY</span>
      </div>

      <div className="sample-strip">
        <div><strong>Load a sample</strong><span>Choose a scenario to see how the rule engine responds.</span></div>
        <div className="sample-buttons">
          <button type="button" onClick={() => loadSample('clean')}>Clean match</button>
          <button type="button" onClick={() => loadSample('missingReceipt')}>Missing receipt</button>
          <button type="button" onClick={() => loadSample('priceHold')}>Price exception</button>
          <button type="button" onClick={() => loadSample('missingVendor')}>Missing references</button>
        </div>
      </div>

      <form className="invoice-form" onSubmit={submit}>
        <section className="panel form-panel">
          <div className="panel-heading form-section-heading"><div className="section-number">01</div><div><h2>Invoice details</h2><p>Enter the header values from the synthetic invoice.</p></div></div>
          <div className="form-grid">
            <div className="form-field"><label htmlFor="invoice-number">Invoice number <span className="required-mark">*</span></label><input id="invoice-number" value={form.invoiceNumber} onChange={(event) => update('invoiceNumber', event.target.value)} maxLength={60} required placeholder="e.g. INV-10045" /></div>
            <div className="form-field"><label htmlFor="invoice-date">Invoice date <span className="required-mark">*</span></label><input id="invoice-date" type="date" value={form.invoiceDate} onChange={(event) => update('invoiceDate', event.target.value)} required /></div>
            <div className="form-field"><label htmlFor="vendor-id">Vendor <span className="required-mark">*</span></label><select id="vendor-id" value={form.vendorId} onChange={(event) => update('vendorId', event.target.value)} required><option value="V-100">V-100 · Northstar Office Supply</option><option value="V-101">V-101 · Cedar Stationery</option><option value="V-200">V-200 · Archived Vendor (inactive)</option><option value="V-999">V-999 · Unknown vendor</option></select></div>
            <div className="form-field"><label htmlFor="purchase-order">Purchase order <span className="required-mark">*</span></label><select id="purchase-order" value={form.purchaseOrderNumber} onChange={(event) => update('purchaseOrderNumber', event.target.value)} required><option value="PO-1001">PO-1001 · Office paper</option><option value="PO-1002">PO-1002 · Inactive vendor PO</option><option value="PO-1003">PO-1003 · Toner (no receipt)</option><option value="PO-404">PO-404 · Not in catalog</option></select></div>
            <div className="form-field"><label htmlFor="currency-code">Currency <span className="required-mark">*</span></label><select id="currency-code" value={form.currencyCode} onChange={(event) => update('currencyCode', event.target.value)}><option value="INR">INR · Indian Rupee</option><option value="USD">USD · US Dollar (will mismatch this PO)</option></select></div>
          </div>
        </section>

        <section className="panel form-panel">
          <div className="panel-heading form-section-heading"><div className="section-number">02</div><div><h2>Invoice lines</h2><p>Line amount is previewed here; the backend performs the authoritative check.</p></div></div>
          <div className="invoice-lines-form">
            {lines.map((line, index) => (
              <div className="invoice-line-form" key={index}>
                <div className="line-form-top"><div className="line-form-number">LINE {String(index + 1).padStart(2, '0')}</div>{lines.length > 1 && <button className="remove-line" type="button" onClick={() => setForm((previous) => ({ ...previous, lines: previous.lines.filter((_, lineIndex) => lineIndex !== index) }))}>Remove</button>}</div>
                <div className="form-grid line-grid">
                  <div className="form-field"><label htmlFor={`po-line-${index}`}>PO line ID <span className="required-mark">*</span></label><input id={`po-line-${index}`} value={line.poLineId} onChange={(event) => updateLine(index, 'poLineId', event.target.value)} maxLength={80} required placeholder="LINE-1" /></div>
                  <div className="form-field"><label htmlFor={`description-${index}`}>Description</label><input id={`description-${index}`} value={line.description} onChange={(event) => updateLine(index, 'description', event.target.value)} maxLength={200} placeholder="What was supplied?" /></div>
                  <div className="form-field"><label htmlFor={`quantity-${index}`}>Quantity <span className="required-mark">*</span></label><input id={`quantity-${index}`} type="number" min="0.01" step="0.01" value={line.quantity} onChange={(event) => updateLine(index, 'quantity', event.target.value)} required /></div>
                  <div className="form-field"><label htmlFor={`unit-price-${index}`}>Invoice unit price <span className="required-mark">*</span></label><input id={`unit-price-${index}`} type="number" min="0.01" step="0.01" value={line.unitPrice} onChange={(event) => updateLine(index, 'unitPrice', event.target.value)} required /></div>
                  <div className="line-preview"><span>Line amount preview</span><strong>{money(lineAmount(line), form.currencyCode)}</strong></div>
                </div>
              </div>
            ))}
            <button className="add-line-button" type="button" onClick={() => setForm((previous) => ({ ...previous, lines: [...previous.lines, { poLineId: 'LINE-1', description: '', quantity: '1', unitPrice: '100.00' }] }))}>＋ Add another invoice line</button>
          </div>
        </section>

        <section className="panel form-panel totals-panel">
          <div className="panel-heading form-section-heading"><div className="section-number">03</div><div><h2>Invoice totals</h2><p>Subtotal is summed from the lines. Tax is supplied by the requester.</p></div></div>
          <div className="totals-grid">
            <div className="calculated-total"><span>Calculated subtotal</span><strong>{money(subtotal, form.currencyCode)}</strong><small>Sum of line amounts</small></div>
            <div className="form-field"><label htmlFor="tax-amount">Tax amount <span className="required-mark">*</span></label><input id="tax-amount" type="number" min="0" step="0.01" value={form.taxAmount} onChange={(event) => update('taxAmount', event.target.value)} required /></div>
            <div className="calculated-total final-total"><span>Preview total</span><strong>{money(total, form.currencyCode)}</strong><small>Subtotal plus tax</small></div>
          </div>
        </section>

        {error && <div className="inline-error form-error" role="alert">{error}</div>}
        <div className="form-footer">
          <p><span className="mini-shield">✓</span> Submitting creates a case and runs checks. It does not post or pay the invoice.</p>
          <div><button className="secondary-button" type="button" onClick={onCancel}>Cancel</button><button className="primary-button" type="submit" disabled={submitting}>{submitting ? 'Running checks…' : 'Submit for triage'} <span aria-hidden="true">→</span></button></div>
        </div>
      </form>
    </>
  );
}

function ReviewDialog({ action, onClose, onSubmit, busy, error }) {
  const [reason, setReason] = useState('');
  const needsReason = action !== 'APPROVE_FOR_NEXT_STEP';
  const copy = {
    APPROVE_FOR_NEXT_STEP: { title: 'Approve for next step?', body: 'This records a reviewer decision for the next manual step. It will not post or pay the invoice.', button: 'Record approval' },
    RETURN: { title: 'Return this case?', body: 'Add a clear reason so the requester knows what needs to be corrected.', button: 'Return to requester' },
    REJECT: { title: 'Reject this case?', body: 'This will record a final rejection. Add the review reason to the case history.', button: 'Record rejection' },
  }[action];

  const submit = (event) => {
    event.preventDefault();
    onSubmit(action, reason);
  };

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <section className="review-modal" role="dialog" aria-modal="true" aria-labelledby="review-modal-title">
        <button type="button" className="modal-close" onClick={onClose} aria-label="Close dialog">×</button>
        <div className={`modal-symbol modal-${action}`}>{action === 'APPROVE_FOR_NEXT_STEP' ? '✓' : action === 'RETURN' ? '↩' : '!'}</div>
        <h2 id="review-modal-title">{copy.title}</h2>
        <p>{copy.body}</p>
        {needsReason && <form onSubmit={submit}>
          <label htmlFor="review-reason">Review reason <span className="required-mark">*</span></label>
          <textarea id="review-reason" value={reason} onChange={(event) => setReason(event.target.value)} maxLength={500} rows={4} required placeholder="Explain what needs attention…" />
          <div className="character-count">{reason.length}/500</div>
          {error && <div className="inline-error" role="alert">{error}</div>}
          <div className="modal-actions"><button type="button" className="secondary-button" onClick={onClose}>Cancel</button><button type="submit" className={action === 'REJECT' ? 'danger-button' : 'primary-button'} disabled={busy}>{busy ? 'Saving…' : copy.button}</button></div>
        </form>}
        {!needsReason && <>
          {error && <div className="inline-error" role="alert">{error}</div>}
          <div className="modal-actions"><button type="button" className="secondary-button" onClick={onClose}>Cancel</button><button type="button" className="primary-button" disabled={busy} onClick={() => onSubmit(action, '')}>{busy ? 'Saving…' : copy.button}</button></div>
        </>}
      </section>
    </div>
  );
}

export default function App() {
  const [session, setSession] = useState(null);
  const [loginBusy, setLoginBusy] = useState(false);
  const [loginError, setLoginError] = useState('');
  const [cases, setCases] = useState([]);
  const [loadingCases, setLoadingCases] = useState(false);
  const [caseListError, setCaseListError] = useState('');
  const [screen, setScreen] = useState('cases');
  const [selectedCase, setSelectedCase] = useState(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [detailError, setDetailError] = useState('');
  const [actionDialog, setActionDialog] = useState(null);
  const [actionBusy, setActionBusy] = useState(false);
  const [actionError, setActionError] = useState('');
  const [agentStatus, setAgentStatus] = useState(null);
  const [agentStatusError, setAgentStatusError] = useState('');
  const [explanationBusy, setExplanationBusy] = useState(false);
  const [explanationError, setExplanationError] = useState('');

  const isReviewer = Boolean(session?.roles?.includes('ROLE_REVIEWER'));

  const refreshCases = async (token = session?.accessToken) => {
    const data = await api('/api/cases', { token });
    const sorted = [...(Array.isArray(data) ? data : [])].sort((left, right) => new Date(right.updatedAt) - new Date(left.updatedAt));
    setCases(sorted);
    setCaseListError('');
    return sorted;
  };

  useEffect(() => {
    if (!session) {
      setAgentStatus(null);
      setAgentStatusError('');
      return undefined;
    }
    let active = true;
    setAgentStatus(null);
    setAgentStatusError('');
    api('/api/agent/status', { token: session.accessToken })
      .then((status) => { if (active) setAgentStatus(status); })
      .catch((error) => { if (active) setAgentStatusError(error.message || 'Could not read local AI configuration.'); });
    return () => { active = false; };
  }, [session]);

  useEffect(() => {
    if (!session) return undefined;
    let active = true;
    setLoadingCases(true);
    setCaseListError('');
    api('/api/cases', { token: session.accessToken })
      .then((data) => {
        if (active) setCases(Array.isArray(data) ? [...data].sort((left, right) => new Date(right.updatedAt) - new Date(left.updatedAt)) : []);
      })
      .catch((error) => { if (active) setCaseListError(error.message); })
      .finally(() => { if (active) setLoadingCases(false); });
    return () => { active = false; };
  }, [session]);

  const login = async (username, password) => {
    setLoginBusy(true);
    setLoginError('');
    try {
      const result = await api('/api/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) });
      setSession(result);
      setSelectedCase(null);
      setScreen('cases');
    } catch (error) {
      setLoginError(error.message || 'Sign in failed. Check your username and password.');
    } finally {
      setLoginBusy(false);
    }
  };

  const openCase = async (id) => {
    setScreen('detail');
    setSelectedCase(null);
    setLoadingDetail(true);
    setDetailError('');
    setExplanationError('');
    try {
      const result = await api(`/api/cases/${encodeURIComponent(id)}`, { token: session.accessToken });
      setSelectedCase(result);
    } catch (error) {
      setDetailError(error.message || 'Could not load this case.');
    } finally {
      setLoadingDetail(false);
    }
  };

  const requestExplanation = async (id) => {
    if (!session || explanationBusy) return;
    setExplanationBusy(true);
    setExplanationError('');
    try {
      const updated = await api(`/api/cases/${encodeURIComponent(id)}/explanation`, {
        token: session.accessToken,
        method: 'POST',
      });
      setSelectedCase(updated);
      try {
        await refreshCases(session.accessToken);
      } catch (refreshError) {
        setCaseListError(refreshError.message || 'The explanation was recorded, but the case queue could not be refreshed.');
      }
    } catch (error) {
      setExplanationError(error.message || 'The explanation request could not be completed.');
    } finally {
      setExplanationBusy(false);
    }
  };

  const requestChat = async (id, question) => api(`/api/cases/${encodeURIComponent(id)}/chat`, {
    token: session.accessToken,
    method: 'POST',
    body: JSON.stringify({ question }),
  });

  const requestPdfText = async (id, formData) => api(`/api/cases/${encodeURIComponent(id)}/pdf-text`, {
    token: session.accessToken,
    method: 'POST',
    body: formData,
  });

  const createCase = async (payload, idempotencyKey) => {
    const created = await api('/api/cases', {
      token: session.accessToken,
      method: 'POST',
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {},
      body: JSON.stringify(payload),
    });
    setSelectedCase(created);
    setScreen('detail');
    try {
      await refreshCases(session.accessToken);
    } catch (error) {
      setCaseListError(error.message || 'The new case was created, but the queue could not be refreshed.');
    }
  };

  const submitReview = async (action, reason) => {
    if (!selectedCase) return;
    setActionBusy(true);
    setActionError('');
    try {
      const updated = await api(`/api/cases/${encodeURIComponent(selectedCase.id)}/review`, {
        token: session.accessToken,
        method: 'POST',
        body: JSON.stringify({ action, reason: reason.trim() || null }),
      });
      setSelectedCase(updated);
      setActionDialog(null);
      try {
        await refreshCases(session.accessToken);
      } catch (refreshError) {
        setCaseListError(refreshError.message || 'The decision was saved, but the queue could not be refreshed.');
      }
    } catch (error) {
      setActionError(error.message || 'The review action could not be recorded.');
    } finally {
      setActionBusy(false);
    }
  };

  const logout = () => {
    setSession(null);
    setCases([]);
    setSelectedCase(null);
    setActionDialog(null);
    setScreen('cases');
    setLoginError('');
    setExplanationError('');
  };

  if (!session) return <LoginScreen onLogin={login} busy={loginBusy} error={loginError} />;

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <BrandMark />
        <div className="sidebar-environment"><span className="environment-dot" /> Synthetic sandbox</div>
        <nav className="side-nav" aria-label="Main navigation">
          <div className="nav-section-label">WORKSPACE</div>
          <button type="button" className={`nav-item ${screen === 'cases' ? 'nav-active' : ''}`} onClick={() => { setSelectedCase(null); setScreen('cases'); }}><span className="nav-icon">▤</span><span>Invoice cases</span><span className="nav-count">{cases.length}</span></button>
          {!isReviewer && <button type="button" className={`nav-item ${screen === 'new' ? 'nav-active' : ''}`} onClick={() => { setSelectedCase(null); setScreen('new'); }}><span className="nav-icon nav-plus">＋</span><span>New submission</span></button>}
        </nav>
        <div className="sidebar-spacer" />
        <div className="sidebar-safety-card"><div className="safety-check">✓</div><strong>Human review required</strong><p>Checks prepare the case. A person makes the decision.</p></div>
        <div className="sidebar-user">
          <div className={`avatar ${isReviewer ? 'avatar-reviewer' : 'avatar-requester'}`}>{isReviewer ? 'RV' : 'RQ'}</div>
          <div className="sidebar-user-copy"><strong>{session.username}</strong><span>{isReviewer ? 'Reviewer' : 'Requester'}</span></div>
          <button type="button" className="logout-button" onClick={logout} title="Sign out" aria-label="Sign out">↗</button>
        </div>
      </aside>

      <main className="main-content">
        <div className="topbar">
          <div className="breadcrumb"><span>AP workspace</span><span className="breadcrumb-separator">/</span><strong>{screen === 'new' ? 'New submission' : screen === 'detail' ? 'Case details' : 'Invoice cases'}</strong></div>
          <div className="topbar-meta"><span className="topbar-live-dot" /> Local demo <span className="topbar-divider" /><span className="user-role-pill">{isReviewer ? 'REVIEWER' : 'REQUESTER'}</span></div>
        </div>

        <div className="content-inner">
          {screen === 'new' && !isReviewer ? (
            <InvoiceForm onCancel={() => setScreen('cases')} onCreate={createCase} />
          ) : screen === 'detail' ? (
            <CaseDetail item={selectedCase} loading={loadingDetail} error={detailError} isReviewer={isReviewer}
              agentStatus={agentStatus} agentStatusError={agentStatusError} explanationBusy={explanationBusy}
              explanationError={explanationError} onExplain={requestExplanation} onChat={requestChat} onExtractPdf={requestPdfText}
              onBack={() => { setSelectedCase(null); setScreen('cases'); }} onReview={(action) => { setActionError(''); setActionDialog(action); }} />
          ) : (
            <CaseList cases={cases} isReviewer={isReviewer} loading={loadingCases} error={caseListError}
              onNew={() => setScreen('new')} onOpen={openCase}
              onRefresh={async () => { setLoadingCases(true); try { await refreshCases(); } catch (error) { setCaseListError(error.message); } finally { setLoadingCases(false); } }} />
          )}
        </div>
        <footer className="app-footer"><span>AP Exception Triage</span><span>Build 0.1 · Synthetic data only · No financial writes</span></footer>
      </main>

      {actionDialog && <ReviewDialog action={actionDialog} onClose={() => setActionDialog(null)} onSubmit={submitReview} busy={actionBusy} error={actionError} />}
    </div>
  );
}
