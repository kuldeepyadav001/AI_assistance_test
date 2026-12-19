# AP Exception Triage — Architecture

This diagram describes the current synthetic demo. It is a modular monolith, not a production finance integration.

```mermaid
flowchart LR
  Browser[React UI\nToken in memory] -->|same-origin /api| Vite[Vite dev proxy]
  Vite --> API[Spring Boot API\nJWT + role checks]
  API --> CaseSvc[Case service\nIdempotency + version checks]
  API --> Rules[Deterministic triage\nBigDecimal + synthetic catalog]
  CaseSvc --> Mongo[(MongoDB\nap_agent_demo\nlocal profile only)]
  Rules --> Catalog[Synthetic vendor / PO / receipt fixtures]
  Mongo --> CaseDocs[Cases + events + version + idempotency digest]
  Mongo --> PolicyDocs[Versioned synthetic policy chunks\noptional embedding metadata]

  API --> Explain[Bounded explanation harness\nopt-in, read-only tools]
  Explain -->|OpenAI-compatible HTTP\nloopback + ephemeral bearer token| Qwen[Local llama.cpp Qwen GGUF]
  Explain --> ReadTools[Allow-listed case-scoped\nvendor / PO / receipt reads]
  ReadTools --> Catalog

  API --> Chat[Case-scoped chat\nowner/reviewer access]
  Chat --> Retriever[Policy retriever\nlexical default / optional cosine top-k]
  Retriever -->|checked-in v1 passages| Policy[ synthetic AP guide\nversion + effective dates]
  Retriever -->|optional /v1/embeddings| BGE[Separate local llama.cpp\nBGE GGUF sidecar]
  Retriever --> PolicyDocs
  Chat -->|selected case checks only| CaseSvc
  Chat -->|exact citations + abstain| Browser

  Browser -->|multipart, authenticated| PDF[PDF text preview endpoint]
  PDF --> PDFBox[PDFBox\n2 MB / 5 pages / 25k chars]
  PDFBox -->|temporary, untrusted text only| Browser
```

## Trust and state boundaries

- **Authoritative decisions:** deterministic rules and the reviewer. Model text never changes checks, status, tolerance, or history.
- **Read-only AI:** the explanation harness has allow-listed case-scoped reads. Case chat has no tools. Direct workflow requests, tool calls, invalid JSON, and non-allow-listed citations fail closed.
- **RAG:** the checked-in fictional guide is versioned, filtered by effective/valid-through dates, and retrieved at small top-k. Lexical retrieval is default. Optional BGE vectors are local and model-tagged; enabling them requires a separate local embedding server. Live BGE/Qwen behavior is not yet device-verified.
- **PDF:** extracted text is returned to the authenticated case owner/reviewer for human preview only. It is not stored, attached to history, included in prompts, indexed, or used for triage. OCR is not supported.
- **Persistence:** default `sandbox`/`test` profiles use in-memory cases. The `local` profile writes to the dedicated `ap_agent_demo` Mongo database and uses optimistic versioning/indexes. The opt-in integration test uses `ap_agent_demo_mongo_test` only.
- **Explicitly absent:** ERP, bank, payment, supplier email, supplier bank-change, OCR for scans, and reconciliation/budget modules.
