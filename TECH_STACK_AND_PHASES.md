# AP Agent — Recommended Tech Stack and Build Phases

**Backend decision:** Spring Boot + Spring AI, based on your existing Spring experience.
**Sandbox toolchain check:** Corretto 21 and Node/npm are available; the project uses Spring Boot 4.2.0, Maven Wrapper, Spring AI 2.1.0, and React + Vite. Backend tests compile the OpenAI-compatible adapter and exercise a local HTTP stub (route, bearer auth, tools payload, and no forced `tool_choice`); no live MongoDB service or real llama.cpp/model round-trip has been tested.
**Working directory:** repository root.
**Project boundary:** synthetic AP workflow only; no production ERP, bank, or supplier data.

## Current implementation snapshot

- **Phase 0:** the draft synthetic contract is in [`PHASE0_WORKFLOW_SPEC.md`](PHASE0_WORKFLOW_SPEC.md). The 1.00% price threshold and all fixtures are assumptions for this demo only—not approved company rules.
- **Phase 1:** deterministic backend API and React/Vite demo UI are implemented. The default profile uses synthetic records and in-memory case storage; a Mongo-backed `local` profile is present but not yet integration-tested against a running MongoDB server.
- **Phase 2 (partial):** Spring AI's OpenAI-compatible client targets local llama.cpp behind a disabled-by-default explanation harness with case-scoped read tools, structured-output/evidence validation, request/tool bounds, and fail-closed tests. Actual local `llama-server` tool calls/model behavior have not been verified; there is no explanation UI.
- **Sandbox verification:** 54 backend unit/API tests pass with `./mvnw clean test`; the frontend production build passes `npm run build`.
- **Not started:** policy RAG, case-scoped chat, document parsing, and future reconciliation/variance modules. Track actual behavior in [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md); track proposed work separately in [`FEATURE_BACKLOG.md`](FEATURE_BACKLOG.md).

## 1. Recommended stack

| Area | Choice | Why this fits this project |
|---|---|---|
| Frontend | React + Vite, JavaScript, plain CSS | Familiar from the previous project, quick to run locally, and enough for intake, case review, and a scoped chat panel. |
| Backend | Amazon Corretto 21 LTS (recommended) + Spring Boot, Maven Wrapper (`mvnw`/`mvnw.cmd`), modular monolith | Builds on your Spring Boot experience; Java 21 is a compatible LTS target, and the project wrapper avoids requiring Maven to be installed globally. |
| AI integration | Spring AI OpenAI-compatible starter pointed at local llama.cpp `llama-server` | Reuses the existing GGUF models and keeps prompts local; the project retains an explicit harness-controlled tool loop. |
| Data | Local MongoDB Community + Spring Data MongoDB; database name `ap_agent_demo` | Keeps the existing local MongoDB workflow. The app uses synthetic records and must not connect to the old CRM database. |
| Validation/contracts | Typed Java DTOs/records, Jakarta Bean Validation, and Jackson | Validate API input, tool arguments/results, state transitions, and parsed model output at runtime. |
| Agent harness | Project-owned bounded orchestrator and allow-listed Java services/tools; no agent framework for v1 | Keeps the loop visible and auditable. The harness—not the LLM—enforces tools, permissions, call limits, and stop conditions. |
| LLM | Local `llama-server` with `qwen2.5-3b-instruct-q4_k_m.gguf`, accessed by Spring AI's OpenAI-compatible client | Keeps prompts and synthetic data local. Chat tool calls require the server's `--jinja` path; the live Windows build/model behavior remains unverified. Review the exact model license for the intended use. The browser never calls the model server directly. |
| RAG | Planned: a separate `llama-server --embedding` process with `bge-small-en-v1.5-q8_0.gguf`; policy chunks and metadata in MongoDB | Not implemented. Do not load BGE for the current AP explanation harness; add retrieval only with the Phase 3 corpus and embedding tests. |
| PDF support | Apache PDFBox for text-based sample PDFs only, after the structured-data flow works | Avoids OCR and image-model complexity in the first complete workflow. |
| Authentication | Spring Security, BCrypt password hashing, and signed JWT; token held in React memory; `submitter` and `reviewer` roles | Demonstrates identity and authorization without storing the token in local storage. Use a locally generated JWT secret. |
| Tests | JUnit 5 + Spring Boot Test/MockMvc for the API; Vitest + React Testing Library for key UI behavior | Covers rules, roles, tools, failure paths, and the review workflow without a large test platform or Docker-dependent test setup. |
| Configuration | Spring Boot externalized configuration from process/IDE environment variables; safe `.env.example` documents names only | Keeps URLs and signing secrets out of Git. The application will not read or copy values from the previous project’s `.env`; local secrets remain untracked. |

### Explicitly not in v1

- Docker, Atlas, cloud LLMs, microservices, Redis, an external job queue, or a separate vector database.
- A live ERP, bank, email inbox, payment rail, or actual supplier/customer information.
- OCR for arbitrary scans, automatic posting/payment, supplier bank changes, or automatically sent email.
- A multi-agent framework or agents that talk to one another.

Use Spring AI's OpenAI-compatible chat integration for local llama.cpp, but keep the project-owned orchestrator responsible for every tool execution and hard call limit. The current code uses an explicitly driven tool loop, not an unbounded convenience loop. If the installed model does not reliably support tool calls or structured output, the backend can gather approved evidence deterministically and ask the model only to explain validated results. Invalid output or model failure still routes to human review.

## 2. Proposed local configuration

Keep the actual values local and private. The new application will use a separate database from the old CRM project.

```text
SPRING_DATA_MONGODB_URI=mongodb://127.0.0.1:27017/ap_agent_demo
LLAMA_CPP_BASE_URL=http://127.0.0.1:<ephemeral-port>/v1
LLAMA_CPP_CHAT_MODEL=qwen2.5-3b-instruct-q4_k_m
LLAMA_CPP_API_KEY=<ephemeral per-run token; do not log or commit>
SPRING_AI_MODEL_CHAT=none  # set to openai when the local provider is enabled
LLAMA_CPP_MODEL_PATH=%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf
JWT_SECRET=<generate locally; never commit>
```

Map these process/IDE environment values through Spring Boot and Spring AI. Only the backend connects to MongoDB and the loopback `llama-server` endpoint; the Windows helper generates a fresh token and port for each run. The Vite app calls the backend through `/api` and never calls the model server directly. Keep local secrets out of Git, and never read or copy credentials from the old project’s environment file.

For a small policy corpus, precompute embeddings at ingestion, filter chunks by policy type/effective date first, then rank the remaining chunks locally. Store the model name, document version, section, and effective date with each chunk. If embedding generation is unavailable, the case goes to review; do not silently use an empty or stale policy result. Reassess the retrieval approach only if a measured corpus-size or latency need appears.

## 3. Build phases and exit gates

Work sequentially: each phase must run and pass its exit checks before starting the next. The first complete **agent** arrives in Phase 2; Phase 1 is a working deterministic baseline, not the final project.

### Phase 0 — Freeze the finance contract and test cases

**Deliverables**

- Activate a supported JDK (target Corretto 21 LTS), choose a compatible Spring Boot/Spring AI release pair, and verify the `llama-server` executable, DLLs, and local GGUF paths. Use the project’s Maven Wrapper, so global Maven installation is optional.
- Define invoice fields, mock vendor/PO/receipt records, requester/reviewer actions, and case states.
- Define a clearly labelled synthetic AP policy for matching tolerances; do not present demo values as real accounting policy.
- Create 10–15 synthetic cases: clean match, duplicate, missing field, unknown vendor, missing receipt, quantity/price mismatch, ambiguous match, and malformed input.
- Record expected results and allowed next steps for every case.

**Exit gate:** A reviewer can read the workflow and agree what “pass,” “hold,” and “needs information” mean before implementation.

### Phase 1 — Runnable deterministic vertical slice

**Build**

- Spring Boot project structure, externalized local configuration, API, React screens, and local MongoDB models.
- Seeded synthetic users with requester/reviewer roles and mock finance records.
- Invoice submission, validation, duplicate check, PO/receipt comparisons, explicit case states, review queue, and append-only case events.
- Read-only lookup tools and deterministic check tools with typed Java contracts and Bean Validation.
- UI for request history and the reviewer’s approve-for-next-step, return, and reject actions.

**Exit gate:** A user can submit a synthetic invoice, see the rule results, have a reviewer decide, and inspect the complete case history without a local model server. Tests cover rules, roles, duplicate submissions, and state transitions.

### Phase 2 — The tool-using LLM agent and harness

**Implemented so far (partial)**

- Spring AI's OpenAI-compatible starter targeting local llama.cpp and a project-owned, explicitly bounded request/tool loop; AI is disabled by default and the backend does not start or download a model. A Windows helper starts a loopback-only `llama-server` with a fresh token.
- Allow-listed read-only tools scoped to the active invoice’s vendor, PO, and invoice PO lines; deterministic checks remain authoritative.
- Typed JSON explanation output with server validation of case status, next step, schema bounds, and evidence references.
- Configurable model-call timeout, model/tool-call/round limits, bounded tool response sizes, and persisted success/disabled/failure traces. Model failure, invalid output, or exhausted bounds never change case status/checks.
- Authenticated status and explanation endpoints; mocked tests cover unavailable model, rejected status/evidence/tool names, and call/round limits.

**Still open**

- Run the installed Qwen2.5 3B GGUF through several read-tool calls on synthetic cases using `llama-server --jinja`; assess tool calling and JSON behavior on the actual Windows build.
- Add an optional UI for the run and tool trace if the demo needs it.
- Do not use real supplier/payment data or represent model text as policy; policy RAG is a later phase.

**Exit gate:** Demonstrate real local llama.cpp tool calls on synthetic cases and safely route malformed output or unavailable-model/timeouts to people. Current workspace code is not yet through this live-model gate.

### Phase 3 — Policy RAG and case-scoped chat

**Build**

- Ingest a small set of synthetic AP policy/SOP documents; extract text from supported sample PDFs only.
- Chunk by section, attach policy/version/effective-date metadata, and only then add the BGE GGUF as a separate `llama-server --embedding` process through `/v1/embeddings`; validate dimensions and retrieval before using it.
- Add a case-scoped, read-only chat: “Why is this invoice held?”, “Which PO line differs?”, or “Which policy section applies?”
- Show citations/source references. If evidence is missing or conflicting, the answer must abstain and the case remains reviewable.

**Exit gate:** Chat answers from the selected case and permitted policy sources, respects user access, cites the evidence, and refuses unsupported questions. It cannot approve, post, pay, or email.

### Phase 4 — Evaluation, fault tolerance, and interview polish

**Build**

- Run the fixed synthetic evaluation set after rule, prompt, model, or retrieval changes.
- Test model unavailable, tool timeout, database error, malformed model JSON, stale/missing policy, unauthorized reviewer action, and duplicate retry.
- Track field accuracy, duplicate detection, match precision, escalation quality, unsupported claims, tool errors, and reviewer corrections.
- Polish the case timeline, feature/capability register, plain-language README, architecture diagram, and a short interview demo script.

**Exit gate:** A fresh local setup can run the demo; normal and failure paths are explainable; no action moves money or disappears on failure.

### Later, only after AP is complete

Add reconciliation and budget-versus-actual workflows as separate domain modules. Reuse authentication, case tracking, audit, tool schemas, model adapter, and UI patterns; define new domain rules and test cases for each. Do not start these modules during the first AP demo.

## 4. Minimum interview demo

1. Sign in as a requester and submit a synthetic invoice.
2. Show the bounded harness using approved tools to retrieve vendor, PO, receipt, and applicable policy evidence.
3. Show deterministic amount/match checks and the agent’s evidence-backed explanation.
4. Ask the case-scoped chat why it was held, then show the cited evidence.
5. Sign in as a reviewer, make a permission-checked decision, and inspect the request/audit timeline.
6. Stop or make the local `llama-server` unavailable and show that the request is retained and routed to manual review.

This sequence demonstrates an agent, tools, harness controls, human approval, local-model use, RAG, and failure handling without pretending to be a production payment system.
