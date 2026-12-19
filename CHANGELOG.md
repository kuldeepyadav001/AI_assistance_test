# Changelog

## 2026-12-08 — Phase 4 evaluation foundation

- Expanded the fixed synthetic triage report with a status confusion matrix, escalation precision/recall, and a false-clearance metric; added a synthetic reviewer-workflow audit report for action/reason persistence.
- Explicitly left live reviewer-correction rate unmeasured because no AI-override label exists in the current schema; return/reject counts are not correction labels.
- Added an opt-in `LiveBgeRagEvaluationTest` for the local endpoint and [`PHASE4_DEVICE_VERIFICATION.md`](PHASE4_DEVICE_VERIFICATION.md) with local model gates and a run-record template.
- Verification: full backend suite **99 reported / 94 executed / 0 failures or errors / 5 gated tests skipped** (4 opt-in Mongo and 1 live BGE); the opt-in Mongo suite previously passed 4/4; frontend production build passes. The live BGE test remains skipped because this sandbox has no BGE server/model. Windows Qwen/BGE and GPU checks remain unrun.

## 2026-12-08 — Verification and demo scope

- Added optional AI explanation trace UI and case-scoped policy chat to the case detail view.
- Added versioned synthetic policy corpus, validity-date filtering, lexical top-k retrieval, model-tagged optional local embeddings, source citations, and fail-closed chat validation.
- Added temporary bounded PDF text preview (2 MB, 5 pages, 25,000 extracted characters), explicit untrusted-text treatment, and owner-scope-before-parse checks. No OCR, storage, chat ingestion, or case mutation.
- Strengthened idempotent submission replay, duplicate handling, Mongo concurrency/version checks, deterministic rule/catalog provenance, and sanitized request-ID API errors.
- Added fixed triage evaluation: status accuracy 13/13; 11 expected escalation cases.
- Verification: full backend suite 95 reported / 91 executed / zero failures and errors (4 opt-in Mongo tests skipped); opt-in Mongo suite 4/4 pass against `ap_agent_demo_mongo_test`, including simultaneous same-key submissions from separate service instances; frontend production build succeeds; synthetic API smoke and persistence-across-restart verification pass.
- Sandbox manual smoke used `ap_agent_demo`; record `2f27d93e-2c0b-41b6-aace-fd19f0a97339` remains there as synthetic test data. No `server/.env` was read or used.
- Real Windows llama.cpp binaries/models/GPU, live model and BGE quality, and production integrations remain unverified and out of scope for the sandbox.
