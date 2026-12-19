# Phase 0 — AP Triage Workflow Contract (Synthetic Demo)

**Status:** Working draft used to build the deterministic baseline. Finance tolerances below are invented demo values, not accounting policy. Please review them before treating the workflow as domain-approved.

## Boundary

- Use synthetic invoices and synthetic vendor, PO, receipt, and policy records only.
- The system gathers evidence, runs deterministic checks, creates a case, and explains the result.
- A passing case becomes **ready for human review**, never automatically approved, posted, or paid.
- A reviewer action means “approve for next step” only. No ERP, bank, payment, supplier email, or bank-detail write is available.

## Minimum invoice contract

- `invoiceNumber`, `vendorId`, `purchaseOrderNumber`, `invoiceDate`, `currencyCode`
- One or more lines: `poLineId`, `description`, `quantity`, `unitPrice`, `lineAmount`
- Header `subtotal`, `taxAmount`, and `totalAmount`
- Use decimal strings in JSON and Java `BigDecimal` for money; never use binary floating point for financial arithmetic.
- Keep the currency consistent with the linked PO; do not perform foreign-exchange conversion in this demo.
- Vendor fixture: ID, display name, and active/inactive state.
- PO fixture: PO number, vendor ID, currency, and lines with ordered quantity and unit price.
- Receipt fixture: received quantity by PO line.

## Synthetic matching rules

1. Required fields must be present; amounts and quantities must be positive; at least one invoice line is required.
2. Duplicate key is normalized `(vendorId, invoiceNumber)` (trim and case-insensitive). A duplicate is held for review.
3. Vendor must exist and be active. A missing vendor/PO/receipt is **needs information**; an inactive vendor or vendor/PO mismatch is **on hold**.
4. PO and invoice currency must match exactly.
5. Each invoice PO line must exist. Invoice quantity may not exceed received quantity; a missing receipt is **needs information**, while an over-receipt is **on hold**.
6. Compare invoice line net amount with `quantity × PO unit price`. Synthetic tolerance is **1.00% of the expected PO line amount**; greater variance is **on hold**. This percentage is a demo assumption only.
7. Invoice `subtotal` must equal the sum of line amounts, and `totalAmount` must equal `subtotal + taxAmount`, to the currency's two-decimal precision. Arithmetic mismatch is **on hold**.
8. No LLM output can change a check, tolerance, or status.

## Case states

- Automated intake result: `NEEDS_INFORMATION`, `ON_HOLD`, or `READY_FOR_REVIEW`.
- Human resolution: `APPROVED_FOR_NEXT_STEP`, `RETURNED`, or `REJECTED`.
- Return/reject requires a reviewer reason. Every status transition appends a timestamped, actor-attributed event.

## Roles

- **Requester:** submit an invoice and view their own cases; cannot review or change a decision.
- **Reviewer:** view the review queue and decide approve-for-next-step, return, or reject.
- UI chat in later phases is case-scoped and read-only. It is not a review control.

## Evaluation fixtures (expected outcomes)

| ID | Scenario | Expected result |
|---|---|---|
| T01 | Exact vendor/PO/receipt match; correct totals | `READY_FOR_REVIEW` |
| T02 | Same normalized vendor and invoice number already exists | `ON_HOLD` |
| T03 | Missing invoice number | `NEEDS_INFORMATION` |
| T04 | Vendor does not exist | `NEEDS_INFORMATION` |
| T05 | Vendor exists but is inactive | `ON_HOLD` |
| T06 | PO is missing | `NEEDS_INFORMATION` |
| T07 | PO belongs to a different vendor | `ON_HOLD` |
| T08 | Invoice and PO currencies differ | `ON_HOLD` |
| T09 | Receipt evidence is missing | `NEEDS_INFORMATION` |
| T10 | Invoice quantity exceeds received quantity | `ON_HOLD` |
| T11 | Price variance is exactly at the synthetic 1.00% boundary | `READY_FOR_REVIEW` |
| T12 | Price variance is over 1.00% | `ON_HOLD` |
| T13 | Header subtotal/total arithmetic does not reconcile | `ON_HOLD` |
| T14 | Zero/negative quantity or amount | `NEEDS_INFORMATION` |
| T15 | Requester attempts a reviewer action | Denied; case remains unchanged |
| T16 | Reviewer returns/rejects without a reason | Denied; case remains unchanged |

## Phase 0 exit gate

The field list, synthetic 1.00% price tolerance, quantity/receipt rule, role boundaries, and expected outcomes above are the proposed demo contract. They are configurable and must not be described as real company policy. The next implementation phase uses only these synthetic fixtures and deterministic rules.
