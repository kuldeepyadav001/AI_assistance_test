# Backend Structure (Quick Guide)

The backend is a Spring Boot API. Start it from `backend/` with `mvnw.cmd` on Windows or `./mvnw` on macOS/Linux.

## Top-level files

- `pom.xml` — Java version and backend dependencies.
- `mvnw`, `mvnw.cmd` — Maven wrappers; no global Maven install needed.
- `application-local.properties.example` — safe local Mongo/password/JWT template. Copy to `application-local.properties`, fill it in, and keep the real file private; it is Git-ignored.
- `src/main/java/ai/arena/apagent/ApAgentApiApplication.java` — application entry point.
- `InfrastructureConfig.java` — shared clock configuration.
- `HealthController.java` — public API health endpoint.

## Java packages (`src/main/java/ai/arena/apagent/`)

### `cases/` — case workflow and storage

- `CaseController.java` — submit, list, read, and review API routes.
- `InvoiceTriageService.java` — creates cases, handles idempotency/duplicates, enforces workflow transitions, and records reviews.
- `InvoiceCase.java` — case record, including checks, events, version, and triage metadata.
- `CaseStore.java` — storage interface; `InMemoryCaseStore.java` is for sandbox/tests, `MongoCaseStore.java` is for the `local` profile.
- `InvoiceCaseMongoRepository.java` — Spring Data MongoDB operations/indexes for cases.
- `InvoiceSubmissionRequest.java`, `InvoiceLineRequest.java` — incoming invoice data shapes.
- `CaseStatus.java`, `CheckOutcome.java`, `ReviewAction.java` — workflow/check/review enums.
- `RuleCheck.java`, `CaseEvent.java`, `TriageMetadata.java` — check results, audit events, and rule/catalog snapshot.
- `ReviewRequest.java` — reviewer action input.
- `CaseNotFoundException.java`, `InvalidIdempotencyKeyException.java`, `WorkflowConflictException.java`, `WorkflowValidationException.java` — safe workflow errors.

### `triage/` and `finance/` — deterministic rules and fake reference data

- `triage/InvoiceTriageEngine.java` — deterministic arithmetic, vendor/PO/receipt, duplicate, currency, and tolerance checks.
- `triage/TriageResult.java` — final status plus check list.
- `finance/FinanceCatalog.java` — read-only catalog interface.
- `finance/SyntheticFinanceCatalog.java` — fabricated demo vendors, purchase orders, and receipts.
- `finance/Vendor.java`, `PurchaseOrder.java`, `PurchaseOrderLine.java` — reference-data shapes.

### `chat/` — case-scoped policy chat and RAG

- `CaseChatController.java` — authenticated chat endpoint; checks case access first.
- `CaseChatEngine.java`, `DisabledCaseChatEngine.java`, `SpringAiCaseChatEngine.java` — chat interface, default-off response, and optional local-model implementation.
- `CaseChatRequest.java`, `CaseChatResponse.java`, `CaseChatDraft.java`, `CaseChatStatus.java` — chat input/output/status.
- `SyntheticPolicyCorpus.java`, `PolicyPassage.java`, `PolicyCitation.java` — loads synthetic guide passages and citation metadata.
- `PolicyRetriever.java` — lexical retrieval by default; optional local embeddings.
- `PolicyChunkDocument.java`, `PolicyChunkMongoRepository.java` — versioned Mongo chunks and optional embedding metadata.

### `agent/` — optional explanation/tool loop (separate from chat)

- `AgentController.java` — explanation/status API routes.
- `CaseExplanationEngine.java`, `DisabledCaseExplanationEngine.java`, `SpringAiCaseExplanationEngine.java` — interface, default-off behavior, and optional bounded local-model explanation.
- `CaseScopedFinanceTools.java` — allow-listed read-only finance lookups.
- `ExplanationDraft.java`, `ExplanationPolicy.java` — model output shape and validation rules.
- `AgentRun.java`, `AgentRunStatus.java`, `AgentNextStep.java`, `AgentStatusResponse.java` — saved trace, outcome/status, allowed next step, and runtime status.
- `ToolCallTrace.java`, `ToolTraceStatus.java` — safe tool-call summary.
- `AgentOutputValidationException.java` — invalid model output error.

### `documents/` — human-only PDF preview

- `CaseDocumentController.java` — owner/reviewer-scoped upload route.
- `SyntheticPdfTextExtractor.java` — bounded PDF text extraction; no OCR or case mutation.
- `PdfTextExtractionResponse.java`, `PdfExtractionException.java` — preview result and safe extraction errors.

### `security/` and `web/` — access control and API errors

- `security/AuthController.java`, `LoginRequest.java`, `AuthResponse.java` — demo login endpoint and data.
- `security/SecurityConfig.java` — endpoint access rules.
- `security/TokenService.java` — JWT creation/validation.
- `web/RequestIdFilter.java` — request ID correlation.
- `web/ApiExceptionHandler.java`, `ApiError.java` — sanitized error responses.

## Resources and profiles (`src/main/resources/`)

- `application.yml` — common settings; AI and embeddings default off.
- `application-sandbox.yml` — in-memory demo profile.
- `application-local.yml` — local Mongo profile; reads the environment variables or the external `backend/application-local.properties` file.
- `application-test.yml` — isolated test profile.
- `policy/synthetic-ap-sop-v1.json` — fabricated versioned policy guide for RAG.

**Model paths are not set in these properties.** The Windows `scripts/run-local-llama.ps1` launcher tries to start only the Qwen chat server, CPU-only on an available loopback port with a fresh per-run bearer token. It starts the backend with chat enabled only after a health check; if Qwen is missing or unhealthy, the backend starts with AI disabled and embeddings off. The launcher token is never printed or saved. It is llama.cpp-based; there is no Ollama-specific integration in this backend.

## Tests (`src/test/`)

`src/test/java/ai/arena/apagent/` mirrors the main packages. Unit/MockMvc tests cover workflow, security, chat/RAG, triage, and PDF behavior. Important gated tests:

- `cases/MongoPersistenceIntegrationTest.java` — opt-in; uses only `ap_agent_demo_mongo_test`.
- `chat/LiveBgeRagEvaluationTest.java` — opt-in; requires a running local BGE embedding server.
- `triage/SyntheticTriageEvaluationTest.java` and `cases/SyntheticReviewerOutcomeEvaluationTest.java` — synthetic evaluation reports.
- `src/test/resources/evaluation/synthetic-chat-eval-v1.json` — fixed synthetic RAG questions and expected citations.
