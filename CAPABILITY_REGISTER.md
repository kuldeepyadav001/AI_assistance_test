# Capability Register — AP Exception Triage

**Purpose:** This is the current truth about the demo, not a list of planned or advertised future features. A capability is marked implemented only when it exists in the repository and its stated limits are explicit.

| ID | Capability | Current state | Verified behavior and limits |
|---|---|---|---|
| AP-01 | Structured invoice intake | **Implemented — synthetic fields only** | React form and `POST /api/cases` accept a bounded typed invoice header and lines. No document upload, OCR, arbitrary format, or vendor email intake. |
| AP-02 | Deterministic field and arithmetic checks | **Implemented** | Required fields, positive values, line multiplication, subtotal, tax, and total are checked with Java `BigDecimal`. Invalid data routes to `NEEDS_INFORMATION`; arithmetic disagreement routes to `ON_HOLD`. |
| AP-03 | Duplicate detection | **Implemented — flag only** | Normalized `(vendorId, invoiceNumber)` matches an earlier case and puts the later submission `ON_HOLD`. Both cases remain visible. No idempotency-key/retry de-duplication or uniqueness guarantee under concurrent submissions yet. |
| AP-04 | Vendor / PO / currency / receipt lookup | **Implemented — fabricated catalog only** | Read-only lookup uses the in-code `SyntheticFinanceCatalog`. Unknown or missing evidence is surfaced. There is no ERP or production finance-system integration. |
| AP-05 | PO line and receipt quantity comparison | **Implemented — synthetic records only** | Invoice lines must map to PO lines; split lines aggregate by PO line before checking against receipt quantity. Missing receipt evidence needs information; known excess quantity is held. |
| AP-06 | Price comparison | **Implemented — fictional tolerance** | Current default is a configurable 1.00% demo tolerance against PO unit price. It is a fixture assumption only—not company policy, tax guidance, or an approved AP rule. No currency conversion. |
| AP-07 | Case storage and operational tracking | **Implemented with profile limits** | Cases hold invoice fields, rule outcomes, evidence references, status, and event history. Default `sandbox`/`test` profiles are in-memory and reset on restart. The optional `local` profile uses MongoDB `ap_agent_demo`; it has not been integration-tested against a running Mongo service in this sandbox. |
| AP-08 | Requester/reviewer access | **Implemented — demo identity only** | BCrypt-hashed in-memory users, signed four-hour JWTs, requester-owned case reads, reviewer queue, and server-side review authorization. Demo users/secrets are not production-ready; no SSO, account lifecycle, refresh tokens, or rate limiting. |
| AP-09 | Human review actions | **Implemented** | A reviewer can approve only a `READY_FOR_REVIEW` case for the next manual step, return, or reject. Return/reject require a reason. The state and actor-attributed event are recorded; approval does not post or pay. |
| AP-10 | Case history | **Implemented at application level** | Submission and review events include actor, timestamp, action, and optional reason. The event list is visible in case details. This is not a tamper-proof audit ledger and does not include failed login, database, or future model/tool events. |
| AP-11 | Failure handling | **Partial** | Input/workflow errors use API responses; unauthorized and forbidden actions are denied; missing evidence fails closed. Database-outage recovery, retries, idempotency, optimistic concurrency, alerting, and model/tool fault handling are not implemented. |
| AP-12 | Reviewer UI / operational case history | **Implemented** | React UI supports requester submissions, reviewer queue, rule explanations, evidence IDs, history, and review forms through same-origin `/api` proxy. UI currently has no chat or policy panel. |
| AI-01 | Spring AI / Ollama harness | **Not implemented** | No model calls or AI tools are active. The Phase 1 workflow is fully deterministic. |
| AI-02 | Evidence-grounded policy RAG | **Not implemented** | No policy corpus, embeddings, vector search, citations, or RAG answer behavior exists yet. |
| AI-03 | Case-scoped read-only chat | **Not implemented** | No chat endpoint or chat UI exists. Future chat must be restricted to the selected case and approved policy evidence; it must never approve/post/pay. |
| DOC-01 | PDF/document extraction | **Not implemented** | Intake is typed form only. No OCR or file parsing. |
| FIN-01 | Invoice posting, payment, bank changes, supplier email | **Not supported / out of scope** | No endpoints or tools for these actions. Do not claim otherwise. |
| MOD-01 | Reconciliation and budget-variance modules | **Not implemented** | Architecture remains a modular monolith; these are later domain modules, not current capabilities. |

## Verification performed

- Backend: `cd backend && ./mvnw clean test` — 28 tests, no failures/errors in the sandbox.
- Frontend: `cd frontend && npm run build` — production bundle compiled successfully.
- The `sandbox` profile was started and tested without a local MongoDB service as a configuration requirement.
- Mongo-backed persistence has not been exercised against a live local MongoDB server; no real finance systems, models, or policies are connected.
