# AP Exception Triage Workspace

A small, demonstrable AP invoice-triage workflow built with a Spring Boot modular monolith and a React + Vite UI. The workflow uses **deterministic synthetic-data checks** as its source of truth and now includes an opt-in Spring AI/Ollama harness for explanatory assistance. The model may explain checks and read case-scoped vendor/PO/receipt records, but it cannot alter checks, status, review actions, or finance records.

> **Hard boundary:** This demo cannot post an invoice, release a payment, change supplier bank details, or send supplier email. “Approve for next step” records a reviewer decision for the next manual step only. No money moves.

## Current build status

- **Phase 0:** synthetic workflow contract drafted in [`PHASE0_WORKFLOW_SPEC.md`](PHASE0_WORKFLOW_SPEC.md). Its **1.00% price tolerance is fictional demo data**, not company policy.
- **Phase 1:** backend API, login/role checks, deterministic triage, case history, reviewer actions, and a React UI are implemented.
- **Phase 2 (partial):** a bounded Spring AI/Ollama explanation harness, role-protected API, case-scoped read-only tools, and fail-closed tests are implemented. AI remains **disabled by default**; a real Ollama/model round-trip has not been verified in this workspace.
- Sandbox verification: `./mvnw clean test` — **52 backend tests pass**; `npm run build` — **passes**.
- The default `sandbox` profile stores cases in memory; they reset when the backend restarts. A separate `local` profile writes to the `ap_agent_demo` MongoDB database when a local MongoDB service is available.
- **Not implemented yet:** policy RAG, chat, document/PDF ingestion, live finance integrations, or production identity. See [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md) and [`FEATURE_BACKLOG.md`](FEATURE_BACKLOG.md).

## Run the sandbox demo

No Docker is used or required. The backend default profile is `sandbox`; it uses synthetic fixtures and in-memory case storage, and does not need MongoDB or Ollama.

### 1. Start the backend

From a terminal in `backend/`:

```bash
./mvnw spring-boot:run
```

On Windows, use the project wrapper `mvnw.cmd` instead. The API starts on `http://localhost:8080`.

### 2. Start the frontend

From another terminal in `frontend/`:

```bash
npm install
npm run dev
```

Open the Vite URL printed in the terminal (normally `http://localhost:5173`). The Vite server proxies `/api` requests to the backend; browser code never calls MongoDB or Ollama.

### 3. Sign in

The sandbox has two deliberately simple demo accounts:

| Role | Username | Password |
|---|---|---|
| Requester | `requester` | `requester-demo-only` |
| Reviewer | `reviewer` | `reviewer-demo-only` |

These are demo-only defaults. They are BCrypt-hashed in the in-memory user store, but they are publicly documented and are **not suitable for any shared, hosted, or production environment**. The UI keeps the short-lived bearer token in memory; refreshing the tab requires signing in again.

Use a requester to submit a clean synthetic invoice or load an exception sample. Sign in as reviewer in a separate session to see the full queue and record `Approve for next step`, `Return`, or `Reject`. Return and reject require a reason. An approval is not an accounting-system posting or payment action.

## Test and build

Backend tests (Java 21):

```bash
cd backend
./mvnw clean test
```

Frontend production build (Node.js/npm):

```bash
cd frontend
npm run build
```

## Profiles and configuration

- **`sandbox` (default):** synthetic fixture catalog plus in-memory case store; no Mongo connection is initialized. Cases vanish on restart.
- **`test`:** same in-memory behavior and test-only credentials/secrets.
- **`local`:** Mongo-backed case store, configured for `mongodb://127.0.0.1:27017/ap_agent_demo` by default. This is an optional direct local Mongo setup; Docker is not part of the project.

For the `local` profile, set `AP_AGENT_JWT_SECRET` to a locally generated Base64-encoded random secret with at least 32 decoded bytes, and set both `AP_AGENT_REQUESTER_PASSWORD` and `AP_AGENT_REVIEWER_PASSWORD`. The Mongo URI can optionally be overridden with `SPRING_DATA_MONGODB_URI`. For example, on a POSIX shell:

```bash
export AP_AGENT_JWT_SECRET="$(openssl rand -base64 32)"
export AP_AGENT_REQUESTER_PASSWORD="choose-a-local-demo-password"
export AP_AGENT_REVIEWER_PASSWORD="choose-another-local-demo-password"
./mvnw -Dspring-boot.run.profiles=local spring-boot:run
```

Do not put secrets in Git. This project does not read, copy, or depend on the previous project’s ignored `server/.env` file. The sandbox fallback JWT secret is known and intended only to make the isolated demo runnable.

### Optional local AI explanation harness

AI is disabled unless `AP_AGENT_AI_ENABLED=true`. The `sandbox`/`test` app starts without Ollama; when enabled, the backend calls the configured local Ollama endpoint and never pulls a model at startup. Make sure the selected model is already installed and review its license before use (the default model identifier is `qwen2.5:3b-instruct`). Keep this synthetic-only; do not send real supplier or payment data.

| Variable | Default | Bound / purpose |
|---|---|---|
| `AP_AGENT_AI_ENABLED` | `false` | Opt-in switch for generated explanations |
| `OLLAMA_BASE_URL` | `http://127.0.0.1:11434` | Local Ollama endpoint; backend-only |
| `OLLAMA_CHAT_MODEL` | `qwen2.5:3b-instruct` | Installed local chat model |
| `AP_AGENT_AI_MAX_TOOL_CALLS` | `4` | Allowed range: 1–12 total read-tool calls per explanation |
| `AP_AGENT_AI_MAX_TOOL_ROUNDS` | `3` | Allowed range: 1–5 tool rounds (model calls are capped at rounds + 1) |
| `AP_AGENT_AI_TIMEOUT_SECONDS` | `30` | Allowed range: 1–120 seconds per model HTTP request |

Only case-scoped vendor, PO, and receipt reads are exposed. Tool outputs are capped, every generated result is schema/evidence/status checked, and failures are persisted as non-success runs without changing deterministic checks or case status. There is no AI UI yet; use the authenticated API endpoints below.

## HTTP surface

All case endpoints require a bearer token. Authorization is enforced by Spring Security and the service layer.

| Method | Path | Role | Purpose |
|---|---|---|---|
| `GET` | `/api/health` | Public | Basic liveness response |
| `POST` | `/api/auth/login` | Public | Authenticate a seeded demo user and issue a signed JWT |
| `POST` | `/api/cases` | `REQUESTER` | Submit typed invoice fields, run deterministic checks, create a case |
| `GET` | `/api/cases` | `REQUESTER`, `REVIEWER` | Requesters see their cases; reviewers see the full synthetic queue |
| `GET` | `/api/cases/{id}` | `REQUESTER`, `REVIEWER` | Read a case; requesters cannot read another owner’s case |
| `POST` | `/api/cases/{id}/review` | `REVIEWER` | Record approve-for-next-step, return, or reject |
| `GET` | `/api/agent/status` | `REQUESTER`, `REVIEWER` | Report whether the optional explanation engine is enabled and its configured bounds |
| `POST` | `/api/cases/{id}/explanation` | Case owner or `REVIEWER` | Record a disabled, generated, or failed explanation run; never changes deterministic status/checks |

After submitting a case, call `POST /api/cases/{id}/explanation` with its ID and bearer token. With the default setting it records a `DISABLED` run; when enabled, successful, unavailable, invalid-output, tool-limit, and stale-case outcomes are recorded separately.

Example login and clean invoice submission (POSIX shell):

```bash
TOKEN=$(curl -s http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"requester","password":"requester-demo-only"}' | python3 -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])')

curl -s http://localhost:8080/api/cases \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "invoiceNumber":"SYN-API-001",
    "vendorId":"V-100",
    "purchaseOrderNumber":"PO-1001",
    "invoiceDate":"2026-12-01",
    "currencyCode":"INR",
    "lines":[{"poLineId":"LINE-1","description":"Printer paper","quantity":10,"unitPrice":100.00,"lineAmount":1000.00}],
    "subtotal":1000.00,
    "taxAmount":180.00,
    "totalAmount":1180.00
  }'
```

Money fields are represented as Java `BigDecimal`. The backend is the authoritative calculator; browser previews are for convenience only. Invalid/missing finance evidence fails closed into `NEEDS_INFORMATION` or `ON_HOLD`. Duplicate normalized `(vendorId, invoiceNumber)` submissions are recorded as separate cases and the later case is held for review; request idempotency keys are not implemented yet.

## Deterministic checks and safety boundary

- Required header and line fields, positive amounts/quantities, line arithmetic, and subtotal/total reconciliation.
- Duplicate detection by trimmed, case-insensitive vendor/invoice number.
- Vendor status, PO vendor linkage, currency match, PO line match, received quantity, and price variance against synthetic catalog data.
- Split invoice lines are aggregated by PO line before comparing with received quantity.
- Reviewer-only actions, reasons for return/reject, terminal-state checks, and time-stamped actor-attributed history events.
- The optional model can only explain completed checks and recommend the deterministic next-step label; output that changes status/next step or cites an unlisted evidence reference is rejected.
- No model output can influence checks; no invoice posting, payment, supplier-email, bank-detail, or other financial write endpoint/tool exists.

See [`DESIGN.md`](DESIGN.md), [`TECH_STACK_AND_PHASES.md`](TECH_STACK_AND_PHASES.md), [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md), and [`FEATURE_BACKLOG.md`](FEATURE_BACKLOG.md) for the boundary, actual behavior, and next phases.
