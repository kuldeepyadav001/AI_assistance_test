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
| AP-10 | Case history | **Implemented at application level** | Submission, review, and explanation-run events include actor, timestamp, and action; AI run records can include generated/disabled/failure status, bounded tool names/status summaries, counts, and elapsed times. No prompts, tool arguments, secrets, or chain-of-thought are stored. This is not a tamper-proof audit ledger. |
| AP-11 | Failure handling | **Partial** | Input/workflow errors use API responses; unauthorized and forbidden actions are denied; missing evidence fails closed. Optional AI model/tool errors, invalid structured output, tool/model limits, and stale completions after a reviewer state change are persisted as non-success runs without changing case status/checks. Database-outage recovery, retries, idempotency, optimistic concurrency, and alerting remain open. |
| AP-12 | Reviewer UI / operational case history | **Implemented** | React UI supports requester submissions, reviewer queue, rule explanations, evidence IDs, history, and review forms through same-origin `/api` proxy. UI currently has no chat or policy panel. |
| AI-01 | Spring AI / Ollama explanation harness | **Implemented — opt-in, local, explanatory only** | `AP_AGENT_AI_ENABLED` defaults to false. When enabled, a bounded Spring AI/Ollama loop exposes only case-scoped read-only vendor/PO/receipt tools, caps tool calls/rounds and model-request timeouts, bounds tool output, validates JSON/status/next step/evidence refs, and records run/tool traces. It cannot change deterministic checks or case status and has no finance-write tools. Mocked fail-closed/limit tests pass; a real local Ollama/model round-trip and model quality are **not yet verified**. No AI UI is implemented. |
| AI-02 | Evidence-grounded policy RAG | **Not implemented** | No policy corpus, embeddings, vector search, citations, or RAG answer behavior exists yet. |
| AI-03 | Case-scoped read-only chat | **Not implemented** | No chat endpoint or chat UI exists. Future chat must be restricted to the selected case and approved policy evidence; it must never approve/post/pay. |
| DOC-01 | PDF/document extraction | **Not implemented** | Intake is typed form only. No OCR or file parsing. |
| FIN-01 | Invoice posting, payment, bank changes, supplier email | **Not supported / out of scope** | No endpoints or tools for these actions. Do not claim otherwise. |
| MOD-01 | Reconciliation and budget-variance modules | **Not implemented** | Architecture remains a modular monolith; these are later domain modules, not current capabilities. |

## Verification performed

- Backend: `cd backend && ./mvnw clean test` — 52 tests, no failures/errors in the sandbox, including mocked AI validation/limit/failure tests and API coverage for disabled explanations.
- Frontend: `cd frontend && npm run build` — production bundle compiled successfully.
- Live sandbox smoke: authenticated status, invoice submission, and disabled-explanation endpoint returned a stored `DISABLED` run while preserving `READY_FOR_REVIEW` status.
- The `sandbox` profile was started and tested without a local MongoDB service as a configuration requirement.
- Mongo-backed persistence has not been exercised against a live local MongoDB server. The Ollama connector is wired but no live local model has been called; no production finance systems or policy sources are connected.
