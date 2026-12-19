# Finance AI Agent Discovery

**Research snapshot:** 8 December 2026
**Status:** Discovery only — no project option has been selected.

## 1. The main takeaway

We do not need to invent a finance task that no company has ever automated. Large finance systems already use AI and automation for invoice processing, reconciliation, financial close, planning, expenses, collections, and payments. A strong interview project can instead show how to handle one real workflow **clearly, safely, and end to end**.

FINRA’s 2026 report says firms in the financial-services industry are pursuing efficiency, especially for internal processes and information retrieval; summarizing and extracting information are among the most common observed uses. So improving a familiar process can be a strong project—the value is in doing it reliably, with less manual effort, and with evidence the user can check. [FINRA report](https://www.finra.org/rules-guidance/guidance/reports/2026-finra-annual-regulatory-oversight-report/gen-ai)

The practical pattern is a blend:

- **Ordinary code and fixed rules** do calculations, amount comparisons, limits, and duplicate checks. These need repeatable answers.
- **AI** helps read messy documents, summarize evidence, or draft an explanation.
- **A workflow and permission layer** decides what may happen next.
- **A person** approves important or uncertain outcomes.
- **An audit record** shows what the system checked and what the person decided.

An agent is more than a chat box: it can gather approved information, choose from a small set of allowed next steps, and hand uncertain work to a person. For finance, it should not be allowed to invent its own authority.

## 2. What finance teams are already automating

| Finance work | What existing systems do | Lesson for our project |
|---|---|---|
| **Accounts payable (AP): supplier invoices** | Microsoft’s Business Central Payables Agent reads invoice PDFs arriving by email, extracts fields, identifies vendors, suggests accounting categories, proposes purchase-order matches, and prepares a draft for review. It stops before posting the invoice. Oracle describes a similar larger workflow that can check invoices against purchase orders, receipts, tax, policy, and fraud rules before routing them for approval. | Invoice work is a real, established problem—not a claim of a brand-new invention. A small, transparent exception queue is a credible demonstration. Keep posting and payment outside the demo. |
| **Reconciliation and financial close** | Microsoft’s Dynamics 365 Finance Account Reconciliation Agent evaluates ledger/subledger exceptions and recommends possible next steps. Its documentation labels the agent a production-ready preview and records activity. SAP’s Financial Closing Assistant coordinates more specialized agents for tasks such as accruals, journal work, matching, reconciliation, and error resolution; users control the agents’ involvement. | “Do the close automatically” is far too broad for a short project. A single reconciliation or exception type is much more achievable. Product availability and release status can vary. |
| **Financial planning and analysis (FP&A)** | Oracle describes a Planning Agent for trend and variance analysis, predictions, and “what-if” scenarios. | A budget-versus-actual explainer can make a useful, low-risk demo if the code calculates the numbers and AI only drafts a source-backed explanation. |
| **Expenses, collections, cash, and payments** | Large finance platforms also describe agents for checking expenses against policy, preparing collection/dispute work, monitoring cash, and suggesting payment timing. These workflows touch employees, customers, or money, so they need stronger review boundaries. | These are real options, but avoid sending messages, changing bank details, releasing payments, or making customer decisions in a first demo. |

These are examples of vendor-described capabilities, not proof that every customer has them enabled or that a vendor’s claimed benefits will apply to our prototype.

## 3. What Demandbase does—and what is not public

Demandbase’s public AI-agent offering is aimed at **go-to-market (GTM)** work: sales, marketing, advertising, and revenue operations. Its agents help teams interpret account and buying signals, summarize account activity, personalize outreach, build buying groups, coordinate workflows, and optimize campaigns. The agents work from shared account and pipeline context. Demandbase also documents administrator controls at the organization, agent, and user-permission levels.

There is a useful distinction around the word **finance**: Demandbase’s sales account summary can include financial signals from public-company 10-K filings. That helps a seller understand an account; it is not an accounts-payable, accounting, or FP&A workflow.

I did not find public documentation describing which AI agents or automations Demandbase’s **own internal finance department** uses. We should not guess or present a general finance demo as if it were already a Demandbase internal project. In an interview, we can say the design is adaptable and ask which finance process the team actually wants improved.

## 4. Feasible project options

All three options below can be completed as a self-contained demo using synthetic data. They do not require access to Demandbase systems, an ERP, a bank, or real customer/vendor records.

### Option A — AP invoice exception triage

**Problem:** AP staff repeatedly read invoice details, check for duplicates, compare invoices with purchase orders/receipts, and chase missing or mismatched information.

**Small demo:** Give the system a small set of sample invoices plus a mock vendor list, purchase orders, and receipts. Deterministic rules check required fields, totals, duplicates, and match tolerances. AI explains the result in plain language and may draft a question for the requester. A reviewer can approve the draft, return it for correction, or hold it.

**Hard boundary:** No creating real vendors, changing bank details, posting journals/invoices, or paying suppliers. Start with structured sample data; arbitrary PDF/OCR support can be an optional later extension, not a dependency for finishing the core project.

**Effort:** Medium.  **Why it is a strong candidate:** It looks like a practical finance workflow, has clear exception cases, and demonstrates an agent without pretending the model should make the accounting decision.

### Option B — Bank/cash reconciliation assistant

**Problem:** A finance user compares bank-statement rows with internal cash-ledger rows and investigates items that do not match.

**Small demo:** Import two CSV files. Code performs exact and rule-based matching; the agent summarizes unmatched or ambiguous items and recommends “review,” “possible match,” or “no match.” The user confirms the result. The demo never clears or posts a ledger transaction automatically.

**Effort:** Low to medium.  **Why it is strong:** It is measurable and can be built without document extraction. The main safety challenge is preventing a convincing but incorrect match from being treated as fact.

### Option C — Budget-versus-actual variance explainer

**Problem:** A finance analyst spends time finding which categories changed and preparing a first draft of the explanation.

**Small demo:** Load a small budget/actual dataset. Code calculates the differences and ranks them. AI drafts a short explanation that points to the specific rows it used. If the dataset does not explain *why* a cost changed, the agent says that the cause is unknown and asks the analyst for context instead of inventing a reason.

**Effort:** Low.  **Why it is strong:** It is the simplest route to a polished, nontechnical demonstration. It is less about autonomous actions and more about decision support.

### Comparison at a glance

| Option | Build risk | Best demonstration of | Main risk to control |
|---|---|---|---|
| AP invoice exception triage | Medium | A multi-step agent workflow with an approval queue | Wrong extraction or a false invoice-to-PO match |
| Bank/cash reconciliation | Low–medium | Deterministic matching, exception handling, and auditability | Incorrectly marking two transactions as a match |
| Budget-versus-actual explainer | Low | Clear finance insights and plain-language AI support | Making up a cause that is not present in the data |

**Provisional guidance, not a final choice:** AP is the most balanced agent demo; reconciliation is the strongest measurable workflow; variance explanation is the safest/simple fallback if time is tight. We should decide only after agreeing which problem you can explain confidently and what the interview is likely to value.

## 5. What we should not attempt in the first version

To avoid a half-finished project, do not make the first version depend on:

- Connecting to a live ERP, Demandbase tenant, bank, email inbox, or payment provider.
- Sending supplier/customer emails or moving money.
- Posting journal entries or approving invoices automatically.
- Supporting every invoice format, every currency, every accounting policy, or every company.
- Building a full month-end close, forecasting platform, or multi-agent enterprise system.
- Adding a complex login/role system before the core workflow works. We can demonstrate a simple requester/reviewer permission boundary after choosing the workflow.

## 6. A definition of “finished”

Whatever option we choose, the first release is complete when it has:

1. One clearly stated user problem and one end-to-end workflow.
2. Synthetic, repeatable example data with expected outcomes.
3. A normal case and realistic failures—for example, missing fields, duplicate input, mismatched amounts, ambiguous data, and an unavailable AI service.
4. A clear review/hold path; uncertain work is not silently approved.
5. An audit record showing the request, checks, source evidence, proposed result, human decision, and final status.
6. Automated tests for the money-related rules and for retries/duplicate requests.
7. A short demo script and plain-language documentation that a nontechnical interviewer can follow.

## 7. Plain-language workflow sketch

```text
A person submits a request or document
                 ↓
The system checks required fields and permissions
                 ↓
Fixed finance rules compare the data and calculate amounts
                 ↓
The AI explains the evidence and suggests an allowed next step
                 ↓
Clear case → show the result; uncertain case → send it to review
                 ↓
A person approves, rejects, or asks for more information
                 ↓
The system records what happened; it never loses a failed request
```

If the model, database, or integration is unavailable, the request should remain visibly **Pending review** or **Needs attention**. It should not disappear, retry a payment, or treat missing evidence as approval. For a demo, the simplest safe recovery is a retry button for safe read-only work and a manual-review queue for everything else.

## Sources reviewed

- [Demandbase AI agents](https://www.demandbase.com/ai-agents/) — public GTM agent workflows.
- [Demandbase Agentbase permissions](https://support.demandbase.com/hc/en-us/articles/47967695430043-Manage-Demandbase-Agentbase-AI-Features) — organization, agent, and user access controls.
- [Demandbase AI Account Summary](https://support.demandbase.com/hc/en-us/articles/40694353605787-Understand-the-AI-Account-Summary-and-Next-Best-Actions) — account summaries, including 10-K financial signals for sales use.
- [Microsoft Business Central Payables Agent overview](https://learn.microsoft.com/en-us/dynamics365/business-central/payables-agent) and [FAQ](https://learn.microsoft.com/en-us/dynamics365/business-central/faqs-payables-agent) — invoice intake, matching, review, and the no-posting boundary.
- [Microsoft Dynamics 365 Finance Account Reconciliation Agent](https://learn.microsoft.com/en-us/dynamics365/finance/general-ledger/acct-rec-agent) — exception recommendations, activity history, and preview status.
- [Oracle finance AI agents](https://www.oracle.com/news/announcement/ai-world-oracle-ai-agents-help-finance-leaders-accelerate-business-insights-and-boost-efficiency-2025-10-15/) — payables, ledger, planning, and payments examples.
- [SAP Financial Closing Assistant](https://www.sap.com/use-cases/joule-assistant/financial-closing-ai) — close orchestration and specialized agent examples.
- [FINRA 2026 report: GenAI and agents](https://www.finra.org/rules-guidance/guidance/reports/2026-finra-annual-regulatory-oversight-report/gen-ai) — financial-services use patterns, testing/monitoring, human oversight, scope, auditability, and sensitive-data risks.
