# AP Agent — Recommended Tech Stack and Build Phases

**Backend decision:** Spring Boot + Spring AI, based on your existing Spring experience.
**Sandbox toolchain check:** Java 21 and Node/npm are available; the project uses Spring Boot 4.2.0, Maven Wrapper, Spring AI 2.1.0, PDFBox 3.0.8, and React + Vite. Sandbox MongoDB integration tests run against a dedicated test database. The OpenAI-compatible adapter is exercised with a local HTTP stub; a real Windows llama.cpp/Qwen/BGE round-trip remains a device-only check.
**Working directory:** repository root.
**Project boundary:** synthetic AP workflow only; no production ERP, bank, or supplier data.

## Current implementation snapshot

- **Phase 0:** synthetic workflow contract is in [`PHASE0_WORKFLOW_SPEC.md`](PHASE0_WORKFLOW_SPEC.md). The 1.00% price threshold and fixtures remain assumptions for this demo only—not approved company rules.
- **Phase 1:** deterministic API/UI, requester/reviewer workflow, structured failure responses, idempotent submissions, versioned case metadata, and a Mongo-backed `local` profile are implemented. Mongo restart persistence and an opt-in dedicated-database concurrency test have been verified in the sandbox.
- **Phase 2:** bounded, read-only Spring AI harness, local llama.cpp configuration/launcher, evidence validation, run traces, UI, timeouts, and failure tests are implemented. Live Qwen tool-call quality on the user's Windows model/build is still unverified.
- **Phase 3:** versioned synthetic guide, lexical top-k retrieval, optional local BGE embedding process, owner-scoped read-only chat, source citations, abstention/direct-action guard, and bounded temporary PDF text preview are implemented. Lexical evaluation passes; live BGE/Qwen behavior remains unverified.
- **Phase 4:** fixed synthetic triage metrics include a confusion matrix, escalation precision/recall, and false-clearance count; a synthetic reviewer workflow audit test and opt-in live-BGE retrieval evaluation harness are present. The device checklist is in [`PHASE4_DEVICE_VERIFICATION.md`](PHASE4_DEVICE_VERIFICATION.md). Live Qwen/BGE quality remains unverified, and a true reviewer-correction rate is not measurable until an explicit override label is added.
- **Sandbox verification:** see the dated run results and limits in [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md). Do not present sandbox verification as a real Windows/GPU/model round-trip.
- **Deferred:** reconciliation and budget modules remain out of scope. Track project features separately from operational cases in [`FEATURE_BACKLOG.md`](FEATURE_BACKLOG.md).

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
| RAG | Checked-in synthetic corpus, deterministic lexical top-k by default, optional separate `llama-server --embedding` with `bge-small-en-v1.5-q8_0.gguf`; versioned chunks and optional vectors in MongoDB | BGE is a separate local process, not loaded by the chat model. Enable only with the PowerShell helper's `-EnablePolicyEmbeddings`; live BGE quality/threshold remains unverified on the user's device. |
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
SPRING_AI_MODEL_CHAT=none  # helper sets openai for the local chat model
LLAMA_CPP_MODEL_PATH=%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf
SPRING_AI_MODEL_EMBEDDING=none  # keep disabled unless the separate BGE server is ready
LLAMA_CPP_EMBEDDING_BASE_URL=http://127.0.0.1:<ephemeral-port>/v1
LLAMA_CPP_EMBEDDING_MODEL=bge-small-en-v1.5-q8_0
AP_AGENT_RAG_EMBEDDING_ENABLED=false
JWT_SECRET=<generate locally; never commit>
```

Map these process/IDE environment values through Spring Boot and Spring AI. Only the backend connects to MongoDB and the loopback `llama-server` endpoint; the Windows helper generates a fresh token and port for each run. The Vite app calls the backend through `/api` and never calls the model server directly. Keep local secrets out of Git, and never read or copy credentials from the old project’s environment file.

For this six-passage synthetic corpus, deterministic lexical retrieval is the default and is covered by a versioned golden set. Optional BGE embeddings are generated by the separate local server, filtered by effective/valid-through dates, and persisted with embedding model name, document version, section, and effective date. If embeddings are explicitly enabled but missing, stale, mismatched, or unavailable, chat returns an unavailable/abstain state; it does not silently treat an empty index as evidence. Tune vector similarity only after running the same fixed evaluation set on the user's actual GGUF build.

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

**Implemented and sandbox-tested**

- Spring AI's OpenAI-compatible starter targets local llama.cpp through a project-owned, explicitly bounded request/tool loop. AI is disabled by default; the backend does not start or download models. The Windows helper binds to loopback, selects an ephemeral port, and generates a per-run bearer token.
- Allow-listed read-only tools are scoped to the active invoice’s vendor, PO, and invoice PO lines; deterministic checks remain authoritative.
- Typed JSON explanation output is validated for case status, next step, schema bounds, and evidence references.
- Configurable model-call timeout, model/tool-call/round limits, bounded tool response sizes, persisted success/disabled/failure traces, and authenticated UI/API status are implemented. Failures never change case status/checks.
- Mock tests cover model unavailable, invalid status/evidence/tool names, and call/round limits. A local HTTP stub exercises the OpenAI route, bearer auth, tools payload, and absence of forced `tool_choice`.

**Still open — device-specific verification**

- Run the installed Qwen2.5 3B GGUF through several read-tool calls on synthetic cases using Windows `llama-server --jinja`; assess actual tool-call/JSON behavior, startup, memory use, and whether GPU offload works on the selected build. Debian sandbox cannot verify Orion's DLLs, Windows executable, or GPU/Vulkan drivers.
- Do not use real supplier/payment data or represent model text as policy.

**Exit gate:** The code and mocked/sandbox gates pass, but the live Windows model round-trip remains open until demonstrated on the user's device.

### Phase 3 — Policy RAG and case-scoped chat

**Implemented and sandbox-tested**

- Added six fictional AP/SOP passages with `synthetic-ap-sop-v1`, exact sections, effective date, and optional valid-through date. Future/expired passages are excluded. In the `local` profile, versioned chunks are stored in MongoDB with optional embeddings and embedding-model metadata.
- Default retrieval is small deterministic lexical top-k. The PowerShell launcher can optionally start a separate BGE `llama-server --embedding` sidecar; retrieval validates dimensions and fails closed on a missing, mismatched, or unavailable embedding index. Live BGE inference has not yet been tested.
- Authenticated `POST /api/cases/{id}/chat` performs case-owner/reviewer access checks before retrieval or model use, scopes evidence to the selected case, rejects unknown citations/tool calls, blocks direct workflow-action requests, and abstains on unrelated or unsupported questions. No chat history is persisted and the chat engine has no tools.
- The UI displays exact policy citation, version/effective/valid-through date, case evidence references, uncertainty, and disabled/error states. AI remains off until explicitly enabled.
- A separate owner-scoped PDF preview supports only small text-based sample files; it does not persist, index, or send extracted text to chat. OCR/scanned PDFs are rejected.
- Fixed lexical retrieval evaluation at top-k 3: recall 5/5 on supported examples; unrelated-query evidence leak 0/1. Mocked chat tests cover citation validation, abstention, direct action block, and model failure.

**Still open — device-specific verification**

- Start Qwen and optional BGE GGUFs on the user's Windows machine; validate `/v1/embeddings`, dimensions, real semantic retrieval, threshold, and cited Qwen responses against the fixed synthetic evaluation set. The lexical fallback does not substitute for a successful BGE/Qwen check when embeddings are explicitly enabled.

**Exit gate:** Access/citation/abstention and lexical gates pass in the sandbox. The live embedding/chat quality gate remains open pending the user's device test.

### Phase 4 — Evaluation, fault tolerance, and interview polish

**Implemented and sandbox-tested**

- Fixed `synthetic-ap-triage-eval-v1` reports status accuracy 13/13, escalation precision/recall 1.000/1.000, and zero false clearances across 11 expected escalations. `synthetic-chat-eval-v1` guards lexical RAG top-k retrieval: recall@3 5/5 on supported queries and unsupported-evidence leak 0/1. A synthetic reviewer workflow test checks action/event/reason persistence (3/3 actions, 2/2 required reasons); it does not claim a human correction rate.
- `LiveBgeRagEvaluationTest` is opt-in and evaluates the same fixed retrieval set against a configured local BGE endpoint. It is skipped by default and remains unrun without a local Windows BGE server. The step-by-step Qwen/BGE runbook is [`PHASE4_DEVICE_VERIFICATION.md`](PHASE4_DEVICE_VERIFICATION.md).
- Unit/API tests cover idempotency conflict, reviewer concurrency, structured request IDs, policy version mismatch, malformed/unsupported PDF, chat citation failure, model failure, and safe no-op behavior. An opt-in live-Mongo test uses only `ap_agent_demo_mongo_test` and checks persisted policy chunks, versioned case/history, idempotent replay and concurrent same-key submissions across service instances, duplicate visibility, and concurrent reviewer conflicts.
- Feature backlog remains separate from invoice cases; capability register states implemented behavior and limits.

**Still open**

- Run the fixed set against actual Qwen/BGE Windows inference and record semantic recall, unsupported claims, response latency, and device results. Current quality metrics are lexical/synthetic only; no claim is made about live-model accuracy. A reviewer-correction metric also remains open until the application explicitly captures an AI recommendation override.
- Finish a fresh end-to-end Windows setup and interview demo after model/server/DLL/device verification. The Linux sandbox cannot close that gate.

**Exit gate:** Core deterministic, persistence, error, lexical-RAG, and PDF-preview tests pass in the sandbox. Live-model evaluation and fresh Windows setup remain open until the device test.

### Later, only after AP is complete

Add reconciliation and budget-versus-actual workflows as separate domain modules. Reuse authentication, case tracking, audit, tool schemas, model adapter, and UI patterns; define new domain rules and test cases for each. Do not start these modules during the first AP demo.

## 4. Minimum interview demo (after Windows model verification)

1. Sign in as a requester and submit a synthetic invoice; show deterministic checks and version/tolerance provenance.
2. Start the bounded Qwen llama.cpp harness, then show approved read-only vendor/PO/receipt tools and a validated explanation. Do not claim this step until it works on the actual Windows build.
3. Ask the case-scoped chat why the case was held and show exact case/policy citations; try an unrelated question and a direct approval request to demonstrate abstention/action blocking.
4. Optionally preview a small synthetic text PDF and show that it is temporary, untrusted, not part of checks/chat, and does not change the case.
5. Sign in as a reviewer, make a permission-checked decision, and inspect the append-only case timeline.
6. Stop or make the local `llama-server` unavailable and show a visible safe failure with no change to deterministic checks or case status.

The sandbox verifies deterministic workflow, persistence, failure behavior, lexical retrieval, and preview limits. Do not describe Windows local-model, BGE semantic retrieval, GPU/Vulkan, or production finance capabilities as verified until they are demonstrated on the user's device.
