# AP Invoice Exception Triage Agent — Design Draft

**Status:** Concept and architecture agreed; a partial Phase 2 explanation harness is now implemented. See [TECH_STACK_AND_PHASES.md](TECH_STACK_AND_PHASES.md) for phase status.
**Working name:** AP Exception Triage Agent.
**Implementation truth:** The sections below describe the target MVP design. Current implemented behavior and gaps are tracked separately in [CAPABILITY_REGISTER.md](CAPABILITY_REGISTER.md). The code now has opt-in, local Spring AI/Ollama explanations, but no live model verification, RAG, chat, or document ingestion.

## 1. Agreed problem and product boundary

**Problem:** Accounts-payable staff spend time reading supplier invoices, checking them against vendor, purchase-order, receipt, and policy information, and chasing missing or mismatched details.

**Goal:** Help a reviewer process one invoice request faster by gathering approved evidence, running reliable checks, explaining exceptions, and preparing a review case.

**The agent does not post invoices, release payments, change supplier bank details, or send supplier emails.** “Approved” in this demo means that a reviewer has approved the prepared case for the next manual step—not that money moved or an accounting record was posted.

The demo uses synthetic data and a small, explicit set of formats and rules. It does not depend on a live ERP, bank, email inbox, or Demandbase tenant.

## 2. LLM plus harness engineering

The LLM is only one part of the agent. The **harness** is the surrounding software that gives it context, limits, tools, verification, persistent state, and safe stopping conditions.

I recommend two deliberate loops rather than an open-ended autonomous loop:

### A. Bounded request-execution loop

1. Create a case with a unique request ID and validate the user’s permission.
2. Read the invoice and related records only through approved, typed tools.
3. Run arithmetic, duplicate, matching, and tolerance checks in ordinary code.
4. Give the model only the relevant evidence and ask for a structured explanation and allowed recommendation.
5. Validate the response shape and verify its cited evidence against tool results.
6. If required evidence is missing, conflicting, or the model/tool is unavailable, stop and route the case to review. Otherwise, prepare the review result.
7. A person approves, returns, or rejects the case. Record the decision and close the request.

The harness sets a small maximum number of model/tool steps, timeouts, and limited retries. The workflow—not the LLM—owns state transitions and authorization. A malformed response or repeated tool-call loop must end in a visible review/error state, not an automatic approval.

### B. Offline evaluation and improvement loop

Keep a versioned set of synthetic invoice cases with expected extracted fields, match results, exceptions, and correct next steps. Whenever rules, prompts, or the model change, run the same cases and compare results before accepting the change.

Track measures such as field accuracy, false matches, duplicate detection, correct escalation, unsupported explanations, tool-call errors, and reviewer corrections. A false auto-match or an unsupported policy claim is more important than a fluent answer. Reviewer corrections can become reviewed test cases; they should not silently fine-tune a model in this demo.

## 3. Workflow and case states

```text
Submit → Validate → Gather evidence → Run rules → Explain → Review → Record outcome
```

Suggested states:

- `RECEIVED`
- `VALIDATING`
- `CHECKS_COMPLETE`
- `READY_FOR_REVIEW`
- `NEEDS_INFORMATION`
- `ON_HOLD`
- `ERROR_REQUIRES_ATTENTION`
- `APPROVED_FOR_NEXT_STEP`, `RETURNED`, or `REJECTED`
- `CLOSED`

A request that hits a timeout or missing dependency stays in the system with its last safe state and an error reason. It is never silently discarded.

## 4. Feature and capability register

This register describes what the demo really can do—not what a future production system might do.

| Feature | MVP capability | Limits and guardrail |
|---|---|---|
| Invoice intake | Accept a defined synthetic invoice record; optionally test a few fixed sample documents later | Do not promise support for arbitrary formats or languages in the first version |
| Field and arithmetic checks | Validate required fields and calculate totals using deterministic code | The LLM does not calculate or alter financial amounts |
| Duplicate check | Compare against the supplied mock invoice set | A possible duplicate is held for a person; do not delete or merge records automatically |
| Vendor / PO / receipt lookup | Read mock records through approved tools | No vendor creation, bank-detail updates, or broad database access |
| Match and tolerance checks | Compare invoice lines, PO lines, and receipt data using explicit rules | Ambiguous or out-of-tolerance results are escalated; no “best guess” match is accepted automatically |
| Policy lookup | Retrieve relevant AP policy/SOP passages with source and effective date | No evidence or conflicting/expired policy means hold and review |
| Explanation and next-step draft | Explain what passed or failed and draft a question for a requester | A draft is not sent automatically; explanation must reference evidence |
| Case-scoped chat | Answer read-only questions about the current case and relevant policy | No unrestricted finance Q&A, cross-user data access, or approval through chat in MVP |
| Human review | Let an authorized reviewer approve for the next manual step, return, or reject | Reviewer action is separate from model output and is checked by the server |
| Audit/request tracking | Show case status, evidence, checks, tool activity, errors, and reviewer outcome | Store useful audit facts; do not store hidden model chain-of-thought |
| Posting, payment, bank changes, external email | Not supported | Explicitly out of scope |

## 5. Tool catalogue and authority levels

The agent may select only tools exposed by the harness. Each tool has a schema, a purpose, an access level, a timeout, and an audit event.

**Read-only tools**

- `get_invoice(case_id)`
- `find_vendor(vendor_reference)`
- `get_purchase_order(po_reference)`
- `get_receipt(po_reference)`
- `retrieve_ap_policy(category, effective_date)`
- `find_possible_duplicates(invoice_fields)`

**Deterministic check tools**

- `validate_invoice_fields(invoice)`
- `calculate_invoice_total(lines)`
- `compare_invoice_to_po(invoice, po)`
- `compare_invoice_to_receipt(invoice, receipt)`

**Limited internal workflow writes**

- `create_review_case(result)`
- `save_reviewer_decision(case_id, decision)` — available only to an authorized reviewer
- `save_draft_question(case_id, text)` — saves a draft but does not send it

There is no arbitrary SQL, shell, browser, payment, posting, or supplier-master tool. Server-side authorization checks every call; a prompt cannot grant permission. Write operations use a request/idempotency key so retries cannot create duplicate cases.

## 6. Modular-monolith architecture and future workflows

Start as **one application with clear internal modules**, not microservices and not several LLM agents talking to each other.

```text
User interface: Intake | Case review | Scoped chat | Request history
                         ↓
                API and authentication
                         ↓
             Workflow coordinator / harness
             ├── AP domain rules and states
             ├── Tool registry and permission checks
             ├── Policy retrieval (RAG)
             ├── LLM adapter (existing local Ollama can be one provider)
             └── Case store and audit trail
```

Future workflow modules can reuse authentication, case tracking, tool controls, the model adapter, audit logging, and review UI:

- **Reconciliation module:** statement-to-ledger matching and exception review.
- **Variance module:** budget-versus-actual calculations and evidence-backed explanation.

They still get their own input schemas, deterministic finance rules, tools, permissions, evaluation cases, and acceptance criteria. Add a module only when its complete workflow is understood. The existing Ollama service can be used through its local API if it is already running; no new container or cloud model is required for the first demo. The rest of the application should continue to route cases to manual review if the model is unavailable.

## 7. RAG and chat boundaries

- Transaction facts—amounts, vendors, PO lines, receipt quantities, duplicate candidates—come from structured tools, not document search.
- RAG is for unstructured AP policies and SOPs. Filter by policy type, effective date, and other relevant metadata; return the exact passage and document version.
- Keep retrieved context small and relevant. If retrieval finds nothing useful or finds conflicting policies, say so and escalate. Do not add a vector database until testing shows it is needed.
- Treat invoice and email text as untrusted data. Instructions written inside an invoice are not instructions to the agent.
- The chat panel is scoped to the selected case. It may use authorized read-only tools and must show the evidence used. An approval, return, or rejection is performed through a separate, permission-checked review action.

## 8. Fault tolerance, security, and audit

- **Model unavailable:** deterministic checks can finish; the explanation is marked unavailable and the case goes to manual review.
- **Tool/database timeout:** preserve the request ID and state; retry only safe, idempotent reads within a limit.
- **Duplicate submission:** use idempotency keys and duplicate checks; do not create a second review case from a repeated request.
- **Missing/conflicting data:** fail closed into `NEEDS_INFORMATION` or `ON_HOLD`.
- **Unauthorized action:** reject server-side and record the event; never rely on a prompt to enforce access.
- **Document prompt injection:** parse the document as evidence only; it cannot change tool permissions or system rules.
- **Audit record:** case/request ID, actor and role, timestamps, input references, rule/policy versions, retrieved source IDs, tool names and outcomes, model/provider version, structured recommendation, errors/retries, and reviewer decision.

## 9. Two kinds of tracking

These should be distinguished so the first demo remains small:

1. **Operational request tracking (in the app):** every submitted invoice gets a case ID, feature type, status, evidence, checks, tools called, errors, and human decision. The user can follow the request from submission to closure.
2. **Feature-request/backlog tracking (project documentation):** record a proposed feature, the user problem, linked workflow, acceptance criteria, priority, status, and evaluation cases. This is a lightweight project backlog—not another AI agent feature in version one.

## 10. “Finished” for the first demo

The demo is complete when a user can submit synthetic invoices; follow one normal case and several exceptions; inspect tool calls and evidence; ask a scoped question; have a reviewer make a permission-checked decision; and see the complete request history. Tests cover the financial rules, role checks, no-evidence behavior, model/tool failure, duplicate submissions, and correct routing to review.

**Next design step before choosing the stack:** agree on the case states, sample invoice fields, matching/tolerance policy, requester/reviewer roles, and which tools are read-only versus internal writes. Then compare the simplest technologies that meet those needs.
