# AP Agent — Recommended Tech Stack and Build Phases

**Stack recommendation:** Locked for this local interview demo, pending verification of the Ollama models already installed.
**Working directory:** repository root.
**Project boundary:** synthetic AP workflow only; no production ERP, bank, or supplier data.

## 1. Recommended stack

| Area | Choice | Why this fits this project |
|---|---|---|
| Frontend | React + Vite, JavaScript, plain CSS | Familiar from the previous project, quick to run locally, and enough for intake, case review, and a scoped chat panel. |
| Backend | Node.js LTS + Express, ES modules, modular monolith | Reuses the user’s existing MERN experience and keeps workflow, tools, rules, and permissions in one explainable application. |
| Data | Local MongoDB Community + Mongoose; database name `ap_agent_demo` | Uses the existing local MongoDB workflow. The app uses synthetic demo records; it must not connect to the old CRM database. |
| Validation/contracts | Zod | Validate API inputs, tool arguments/results, state transitions, and model JSON at runtime. |
| Agent harness | Small project-owned runner and allow-listed Node tools; no LangChain/LangGraph for v1 | The workflow is small enough to keep the loop visible and auditable. The harness—not the LLM—enforces tools, permissions, limits, and stop conditions. |
| LLM | Existing local Ollama service through the backend API | Keeps prompts and synthetic data local and avoids requiring a cloud model. Model/tool-call support is checked before pinning the model name. The browser never calls Ollama directly. |
| RAG | Ollama embeddings; policy chunks and metadata in MongoDB; filtered top-K similarity in the backend for the small demo corpus | Avoids Atlas, Docker, and a separate vector database. Keep the retriever behind an interface so it can be replaced if the corpus grows. |
| PDF support | `pdfjs-dist` for text-based sample PDFs only, after the structured-data flow works | Avoids adding OCR and image-model complexity to the first complete workflow. |
| Authentication | `bcryptjs` + signed JWT, held in React memory; `submitter` and `reviewer` roles | Demonstrates identity and authorization without storing the token in local storage. Use a locally generated JWT secret. |
| Tests | Node’s built-in `node:test` + Supertest for the API; Vitest + React Testing Library for key UI behavior | Covers rules, roles, tools, failure paths, and the review workflow without introducing a large test platform. |
| Configuration | Local `.env` and a safe `.env.example`; root `.gitignore` already ignores `.env` files | Keeps local URLs and signing secrets out of Git. Never copy secrets from the previous project’s `.env`. |

### Explicitly not in v1

- Docker, Atlas, cloud LLMs, microservices, Redis, an external job queue, or a separate vector database.
- A live ERP, bank, email inbox, payment rail, or actual supplier/customer information.
- OCR for arbitrary scans, automatic posting/payment, supplier bank changes, or automatically sent email.
- A multi-agent framework or agents that talk to one another.

If the installed Ollama model does not reliably support native tool calls or structured output, the app still uses the same harness: the backend supplies only validated tool results and accepts only schema-checked model output. The business workflow does not depend on a particular model feature.

## 2. Proposed local configuration

Keep the actual values local and private. The new application will use a separate database from the old CRM project.

```text
MONGODB_URI=mongodb://127.0.0.1:27017/ap_agent_demo
OLLAMA_BASE_URL=http://127.0.0.1:11434
OLLAMA_CHAT_MODEL=<choose from the installed local models>
OLLAMA_EMBEDDING_MODEL=<choose from the installed local models>
JWT_SECRET=<generate locally; never commit>
```

Only the backend connects to MongoDB and Ollama. The Vite app calls the backend through `/api`; browser code does not call `localhost:11434`.

For a small policy corpus, precompute embeddings at ingestion, filter chunks by policy type/effective date first, then rank the remaining chunks locally. Store the model name, document version, section, and effective date with each chunk. If embedding generation is unavailable, the case goes to review; do not silently use an empty or stale policy result. Reassess the retrieval approach only if a measured corpus-size or latency need appears.

## 3. Build phases and exit gates

Work sequentially: each phase must run and pass its exit checks before starting the next. The first complete **agent** arrives in Phase 2; Phase 1 is a working deterministic baseline, not the final project.

### Phase 0 — Freeze the finance contract and test cases

**Deliverables**

- Define invoice fields, mock vendor/PO/receipt records, requester/reviewer actions, and case states.
- Define a clearly labelled synthetic AP policy for matching tolerances; do not present demo values as real accounting policy.
- Create 10–15 synthetic cases: clean match, duplicate, missing field, unknown vendor, missing receipt, quantity/price mismatch, ambiguous match, and malformed input.
- Record expected results and allowed next steps for every case.

**Exit gate:** A reviewer can read the workflow and agree what “pass,” “hold,” and “needs information” mean before implementation.

### Phase 1 — Runnable deterministic vertical slice

**Build**

- Project structure, local configuration, API, React screens, and local MongoDB models.
- Seeded synthetic users with requester/reviewer roles and mock finance records.
- Invoice submission, validation, duplicate check, PO/receipt comparisons, explicit case states, review queue, and append-only case events.
- Read-only lookup tools and deterministic check tools with Zod schemas.
- UI for request history and the reviewer’s approve-for-next-step, return, and reject actions.

**Exit gate:** A user can submit a synthetic invoice, see the rule results, have a reviewer decide, and inspect the complete case history without Ollama. Tests cover rules, roles, duplicate submissions, and state transitions.

### Phase 2 — The tool-using LLM agent and harness

**Build**

- An Ollama provider adapter and a bounded request loop.
- Allow-listed read tools; backend-controlled deterministic checks; strict JSON result schema such as `status`, `summary`, `evidenceRefs`, `uncertainties`, and `nextStep`.
- Validate every model result and every evidence reference. The model may explain a result or request an allowed read; it cannot authorize itself or perform a financial write.
- Maximum loop/tool-call count, timeouts, limited safe retries, request IDs, and fallback to a manual review state.
- Tool-call trace in the UI: tool name, purpose, result, and elapsed time, without exposing secrets or hidden chain-of-thought.

**Exit gate:** The agent demonstrates several real tool calls on a synthetic case, explains a match or exception using returned evidence, and safely routes invalid output or an unavailable model to a person.

### Phase 3 — Policy RAG and case-scoped chat

**Build**

- Ingest a small set of synthetic AP policy/SOP documents; extract text from supported sample PDFs only.
- Chunk by section, attach policy/version/effective-date metadata, create local embeddings, and retrieve only relevant current sections.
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
6. Turn off or make Ollama unavailable and show that the request is retained and routed to manual review.

This sequence demonstrates an agent, tools, harness controls, human approval, local-model use, RAG, and failure handling without pretending to be a production payment system.
