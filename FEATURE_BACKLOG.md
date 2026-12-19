# Feature Backlog — Project Work (Separate from Invoice Cases)

This file tracks proposed product/engineering work. **Operational invoice requests are separate records in the application’s case store** and must not be mixed into this feature list. No feature-request intake UI/API exists yet; changes to this backlog are project-level planning.

Priority guide: **P0** = required before any shared/production use; **P1** = next demo milestone; **P2** = follow-on; **Later** = only after AP is complete. Status values describe repository work, not invoice-case statuses.

| ID | Priority | Feature / problem | Acceptance criteria | Status |
|---|---:|---|---|---|
| F-01 | P0 | Secure non-demo identity and secret management | Replace seeded demo accounts with approved identity; configure secret rotation and account lifecycle; remove public defaults from any hosted environment; verify role claims and access tests. | Open — required before shared use |
| F-02 | P1 | Durable, concurrency-safe case persistence | Exercise `local` Mongo profile with a local MongoDB service; add indexes; make case updates/state transitions atomic or version-checked; prove concurrent reviewer actions cannot overwrite history. | Open |
| F-03 | P1 | Submission idempotency and duplicate race handling | Same `Idempotency-Key` retry returns one case; distinct submissions with same vendor/invoice number remain separately visible and later case is flagged; verify concurrent duplicate submissions safely. | Open |
| F-04 | P1 | Explicit catalog and rule versioning | Store catalog/rule version and source timestamps on each case; make the fictional tolerance easy to replace and surface its source in the UI/API. | Open |
| F-05 | P1 | Structured operational failure states | Preserve request ID and last safe state for persistence/tool/model timeouts; bounded retry only for safe reads; visible and testable error state with no silent loss. | Open |
| F-06 | P1 | Spring AI harness with a bounded tool loop | Use Spring AI's OpenAI-compatible client with local llama.cpp; expose only allow-listed read tools; cap model/tool turns and timeouts; validate structured explanations and evidence references; route failures to people; never grant financial write tools. | In progress — API, local adapter, read-only tools, bounds, and mocked fail-closed tests implemented; live `llama-server` verification and optional UI remain |
| F-07 | P2 | Policy corpus and evidence-grounded RAG | Ingest synthetic AP/SOP passages with version/effective date; retrieve small relevant top-k; cite exact source/section; abstain on missing, stale, or conflicting evidence. | Planned — Phase 3 |
| F-08 | P2 | Case-scoped read-only chat | Restrict conversation to the active case and permitted policy evidence; enforce server-side ownership; display sources; deny approval, posting, payment, email, and cross-case access. | Planned — Phase 3 |
| F-09 | P2 | Demo PDF text extraction | Support only an explicitly bounded text-PDF sample path; reject unsupported/scanned files clearly; keep OCR out unless separately evaluated; add malicious/untrusted document tests. | Planned — after typed intake |
| F-10 | P2 | Operational metrics and evaluation harness | Expand fixed synthetic test set; measure matching, duplicate detection, escalation, evidence grounding, reviewer corrections, tool errors, and model failures before changing prompts/models/rules. | Planned — Phase 4 |
| F-11 | P2 | Feature request intake (optional app feature) | If users need in-product feature suggestions, add a separate feature-request entity, queue, actor, status, and acceptance criteria; never store it as an invoice case. | Open — confirm need before implementation |
| F-12 | Later | Reconciliation domain module | Add statement-to-ledger inputs, deterministic matching rules, separate case type and permissions, evaluation fixtures; reuse only shared infrastructure after AP is complete. | Deferred |
| F-13 | Later | Budget variance domain module | Add budget/actual data contract, deterministic variance calculations, source-grounded explanation, separate permissions and evaluation cases after AP is complete. | Deferred |

## Change control

- Keep this list separate from the application's invoice-case queue.
- Turn a backlog item into work only after defining user problem, acceptance criteria, safety boundary, and tests.
- Do not represent a planned or partially built feature as an available capability; update [`CAPABILITY_REGISTER.md`](CAPABILITY_REGISTER.md) only after implementation and verification.
- Finance tolerances, policy content, and sample data remain synthetic until an authorized policy owner supplies real requirements.
