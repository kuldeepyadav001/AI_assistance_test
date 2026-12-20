# AP Exception Triage Workspace

A synthetic AP invoice-triage demo built with Spring Boot, Spring AI, local MongoDB, and React + Vite. Deterministic rules and human review are authoritative. The optional local model can explain selected-case evidence and retrieve the checked-in fictional guide; it cannot change a case decision.

> **Hard boundary:** This project does not connect to a live ERP, bank, payment rail, email inbox, supplier system, or real policy source. It cannot post invoices, release payments, edit supplier bank details, or email suppliers. “Approve for next step” records a human reviewer decision for a later manual step only. Use synthetic data only.

## Current status

- **Phase 1:** deterministic intake/review UI and API, optimistic case versioning, owner-scoped idempotency, structured request-ID errors, configurable rule/catalog provenance, and local Mongo persistence are implemented.
- **Phase 2:** bounded Spring AI explanation harness, read-only finance tools, trace UI, timeout/fail-closed tests, and a Windows local llama.cpp launcher are implemented. AI remains disabled unless explicitly started. A real Qwen/Windows `llama-server` round-trip is **not yet device-verified**.
- **Phase 3:** a versioned synthetic guide, lexical top-k retrieval, optional BGE embeddings, owner-scoped read-only chat/citations, and temporary bounded PDF text preview are implemented. BGE/Qwen live behavior remains **unverified**.
- **Phase 4:** synthetic triage metrics now include confusion matrix, escalation precision/recall, and false-clearance count; a synthetic reviewer-outcome audit test and opt-in live-BGE evaluation gate are added. Windows Qwen/BGE quality remains unverified. True reviewer-correction rate is intentionally unreported until explicit override feedback is modeled.
- **Verification:** see [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md) for exact current sandbox results and limitations. Do not equate sandbox checks with local Windows, model, GPU, or production-system verification.

## Requirements

- Java 21 (Amazon Corretto 21 is supported); Maven is not required because the Maven Wrapper is included.
- Node.js/npm for the React UI.
- MongoDB Community only for the optional `local` profile. The default `sandbox` profile is in-memory.
- Optional Windows AI: the local llama.cpp server binary and Qwen GGUF; BGE GGUF only when enabling policy embeddings. These binaries/models are not committed or downloaded by this project.

## Run the no-model sandbox

### 1. Start the API

From `backend/`:

```bash
./mvnw spring-boot:run
```

On Windows, use `mvnw.cmd`. The default `sandbox` profile binds to port 8080 and uses fictional fixtures plus in-memory case storage. Cases reset when the API restarts. AI and policy embeddings are disabled by default.

### 2. Start the UI

From `frontend/` in a second terminal:

```bash
npm install
npm run dev
```

Open the Vite URL printed by npm (normally `http://localhost:5173`). Vite proxies `/api` to the backend. The browser never connects to MongoDB or llama.cpp directly.

### 3. Sign in

The isolated demo has two deliberately simple accounts:

| Role | Username | Password |
|---|---|---|
| Requester | `requester` | `requester-demo-only` |
| Reviewer | `reviewer` | `reviewer-demo-only` |

These public demo defaults are **not for shared, hosted, or production environments**. Tokens are held in React memory, not local storage; refreshing the tab requires a new sign-in.

A requester can submit and view their own synthetic cases. A reviewer can see the synthetic queue and approve-for-next-step, return, or reject. Return/reject require a reason. A passing case is only ready for review; no case is automatically approved or paid.

## Optional durable local Mongo profile

The `local` profile uses the separate database `ap_agent_demo` (default URI `mongodb://127.0.0.1:27017/ap_agent_demo`). It requires locally supplied app passwords and a Base64 JWT secret with at least 32 decoded bytes. Do not use or copy the old project's `server/.env`.

The four `application*.yml` files have distinct roles: shared defaults, the in-memory `sandbox`, persistent Mongo `local`, and isolated `test`. The key settings are:

- `SPRING_PROFILES_ACTIVE` chooses the profile. The default is `sandbox`, which deliberately disables MongoDB.
- `SPRING_DATA_MONGODB_URI` chooses the Mongo server and database; the local default is `ap_agent_demo`.
- `AP_AGENT_REQUESTER_PASSWORD`, `AP_AGENT_REVIEWER_PASSWORD`, and `AP_AGENT_JWT_SECRET` secure app sign-in/tokens. They are not Mongo credentials and belong only in the ignored local properties file or process environment.
- `LLAMA_CPP_BASE_URL`, `LLAMA_CPP_API_KEY`, `LLAMA_CPP_CHAT_MODEL`, `SPRING_AI_MODEL_CHAT`, and `AP_AGENT_AI_*` configure local Qwen and bounded calls; AI is off by default and the launcher supplies its run-specific endpoint/token.
- `AP_AGENT_RAG_*` and `LLAMA_CPP_EMBEDDING_*` support optional BGE retrieval; BGE is off in the normal run, which uses lexical search.
- `AP_AGENT_TRIAGE_*` are fictional tolerance/version/provenance settings saved with each case, not real company policy.

**Editable properties-file option (PowerShell):** copy `backend/application-local.properties.example` to `backend/application-local.properties`, replace the three `REPLACE_WITH_...` values, and save it. The real file is ignored by Git. It maps `SPRING_DATA_MONGODB_URI`, `AP_AGENT_REQUESTER_PASSWORD`, `AP_AGENT_REVIEWER_PASSWORD`, and `AP_AGENT_JWT_SECRET` to Spring properties. `SPRING_PROFILES_ACTIVE=local` must still be set in the shell:

```powershell
Copy-Item .\backend\application-local.properties.example .\backend\application-local.properties
notepad .\backend\application-local.properties
$env:SPRING_PROFILES_ACTIVE = 'local'
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

Generate a random Base64 secret in PowerShell and paste its output into the properties file:

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
[Convert]::ToBase64String($bytes)
$rng.Dispose()
```

Alternatively, set the four values as process environment variables, as in [`LOCAL_RUN_CHECKLIST.md`](LOCAL_RUN_CHECKLIST.md).

The Mongo profile creates indexes and stores case versions, append-only events, idempotency digests, rule/catalog/tolerance snapshots, and the versioned synthetic policy chunks. The optional integration test uses and clears cases only in the separate `ap_agent_demo_mongo_test` database:

```powershell
Set-Location .\backend
.\mvnw.cmd -Dap-agent.mongodb.integration=true -Dtest=MongoPersistenceIntegrationTest test
```

Do not point this test at `ap_agent_demo` or any other database containing data you need. The integration test is skipped by the regular test suite unless the explicit system property is set.

## Optional local Qwen model

The default Spring `sandbox` profile can run without AI. For the primary local-model demo, start the backend with the launcher: it tries to start Orion's Qwen through `llama-server` on every run, CPU-only, using a fresh loopback port and per-run bearer token. If Qwen passes its startup health check, AI is enabled; if not, the backend still starts in no-AI mode and the deterministic AP workflow remains available. If Qwen stops responding after startup, the AI request reports unavailable; case checks and status are unchanged, and human review remains available. Restart the launcher to try again. This uses only Orion's model/server; it does not add Orion UI or runtime features. Ollama is not configured in this project.

From the repository root, stop any existing backend and run:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-local-llama.ps1 `
  -OrionRepo 'C:\path\to\your\Orion'
```

Replace the example Orion directory with its actual location. The default model path is `%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf`; pass `-ModelPath 'C:\actual\path\to\qwen.gguf'` if yours differs. The launcher selects an available loopback port and creates a fresh bearer token for that run; neither token nor port needs to be configured manually. AI is enabled only after Qwen passes its health check; policy search remains lexical. To persist cases in Mongo, set `$env:SPRING_PROFILES_ACTIVE = 'local'` in this same PowerShell session before running the launcher; otherwise the app stays in in-memory `sandbox` mode. Keep the launcher terminal open while using the UI. See [`LOCAL_RUN_CHECKLIST.md`](LOCAL_RUN_CHECKLIST.md) for the run order.

BGE embedding inference is deferred, and PDF preview is optional; neither is required for this Qwen startup.

## Idempotency, versioning, and failure behavior

- `POST /api/cases` accepts an optional `Idempotency-Key` header. Repeating the same key and payload for the same authenticated owner returns the original case; reusing it with a different payload returns `409 WORKFLOW_CONFLICT`.
- A distinct submission with the same normalized vendor/invoice number remains visible as a separate case and is flagged for review. Do not reuse an idempotency key to represent a new invoice.
- Local Mongo uses optimistic version checks for reviewer/state writes. Structured API errors include an `X-Request-Id` response header and request ID in the body where applicable.
- Database failures return a safe error; for ambiguous submission outcomes, inspect history and retry only with the same idempotency key. AI/RAG/PDF paths never change deterministic rules or case status.
- Each case snapshots `synthetic-ap-rules-v1`, `synthetic-catalog-v1`, evaluation time, fictional tolerance, and its synthetic configuration source. These are demo values, not approved policy.

## Case-scoped chat and PDF preview

The case detail UI offers:

- **Policy chat:** only the selected case summary/relevant deterministic checks and small retrieved passages from the fictional guide are provided to the local model. Responses must use exact allowed citations. Unrelated/unsupported questions abstain. Direct requests to approve, reject, post, pay, send email, or change records are blocked. Chat is read-only, has no tools, is not persisted, and is available only when Qwen passes the launcher's startup check.
- **Text-PDF preview:** requester/reviewer must have access to the selected case. Uploads are limited to 2,000,000 bytes, five pages, and 25,000 extracted characters. Scanned/image-only PDFs, encrypted/invalid PDFs, and OCR are unsupported. The extracted text is a temporary human preview only: it is not stored, added to the policy corpus, sent to AI, used for triage, or attached to case history. Prompt-like document text is marked untrusted. Use synthetic PDFs only.

## HTTP surface

All case paths require a bearer token and server-side authorization.

| Method | Path | Role | Purpose |
|---|---|---|---|
| `GET` | `/api/health` | Public | Basic liveness response |
| `POST` | `/api/auth/login` | Public | Authenticate a demo user and issue a signed JWT |
| `POST` | `/api/cases` | `REQUESTER` | Submit typed invoice fields and run deterministic checks; optional `Idempotency-Key` |
| `GET` | `/api/cases` | Requester / reviewer | Requester sees own cases; reviewer sees the synthetic queue |
| `GET` | `/api/cases/{id}` | Owner / reviewer | Read an authorized case and history |
| `POST` | `/api/cases/{id}/review` | `REVIEWER` | Approve for next manual step, return, or reject |
| `GET` | `/api/agent/status` | Requester / reviewer | Show optional local explanation harness status/bounds |
| `POST` | `/api/cases/{id}/explanation` | Owner / reviewer | Record disabled/generated/failed explanation run; does not change checks/status |
| `POST` | `/api/cases/{id}/chat` | Owner / reviewer | Read-only case/policy chat; disabled by default |
| `POST` | `/api/cases/{id}/pdf-text` | Owner / reviewer | Bounded, temporary text extraction for human preview only (`multipart/form-data`, part `file`) |

## Test and build

Full backend tests (Java 21):

```bash
cd backend
./mvnw -q clean test
```

Frontend production build:

```bash
cd frontend
npm run build
```

The fixed synthetic triage evaluation reports 13/13 expected statuses, escalation precision/recall of 1.000/1.000, and zero false clearances across 11 expected escalations. The lexical RAG evaluation reports recall@3 of 5/5 supported queries and 0/1 unrelated-query leakage. Run the sandbox evaluations with `./mvnw -q -Dtest=SyntheticTriageEvaluationTest,TriageEvaluationMetricsTest,SyntheticReviewerOutcomeEvaluationTest,SyntheticChatEvaluationTest test`. The reviewer workflow test measures audit/reason persistence, not a real correction rate. Opt-in local Mongo instructions are above; the opt-in live BGE test and Windows procedure are in [`PHASE4_DEVICE_VERIFICATION.md`](PHASE4_DEVICE_VERIFICATION.md). Real model and Windows hardware checks must be run separately and recorded as device verification, not sandbox verification.

## Project boundaries and planning

- Synthetic finance catalog and policy guide only. No production supplier/customer data or real accounting policy is included.
- No automatic approve/post/pay/email/bank actions; human review remains the decision point.
- Reconciliation and budget variance are deferred separate domain modules, not part of this AP project milestone.
- Project feature planning is in [`FEATURE_BACKLOG.md`](FEATURE_BACKLOG.md), separate from invoice cases in the application.
- Actual verified behavior and limits are in [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md); architectural decisions and remaining gates are in [`TECH_STACK_AND_PHASES.md`](TECH_STACK_AND_PHASES.md).
