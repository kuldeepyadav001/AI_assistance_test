# AI-Assisted Development Exercises

Use the existing codebase. Students should first inspect and explain it, then plan changes, implement incrementally, test, and review their Git diff.

## Task 1 — Lead assignment
Add an `assignedTo` field to a lead. Build an endpoint and UI control to assign a lead to one of the sales representatives:
- Asha Sharma
- Rohan Mehta
- Priya Verma

Acceptance criteria:
- Existing leads remain valid when the field is absent.
- The lead list displays the assignee.
- Users can assign or change the assignee.
- Invalid assignee names are rejected.

## Task 2 — Filtering and pagination
Add filters for status and source, plus server-side pagination.
Acceptance criteria:
- API accepts `status`, `source`, `page`, and `limit`.
- Response includes `items`, `page`, `limit`, `total`, and `totalPages`.
- Filters can be combined with search.
- UI has previous/next controls and displays the result count.

## Task 3 — Lead notes / activity timeline
Allow users to add timestamped notes to a lead.
Acceptance criteria:
- Notes are stored against the lead.
- Each note has text and createdAt.
- Empty notes are rejected.
- Notes are shown oldest-first or newest-first consistently.
- A lead's notes can be added without overwriting other lead fields.

## Task 4 — Duplicate lead prevention
Prevent creation of a lead when another lead has the same email (case-insensitive).
Acceptance criteria:
- Normalize email before comparing.
- Return HTTP 409 with a useful error message.
- The frontend displays the error.
- Explain the difference between application-level checks and database unique indexes.

## Task 5 — Dashboard analytics
Add:
- Leads grouped by status.
- Leads grouped by source.
- Conversion rate (`converted / total * 100`).
Acceptance criteria:
- Calculations are performed by the backend.
- Empty datasets do not cause division-by-zero errors.
- UI shows meaningful empty states.

## Task 6 — Validation and error handling
Improve server-side validation for name, email, company, status, and source. Add consistent API error responses and useful frontend error states.

## Task 7 — Authentication and authorization (advanced)
Implement JWT-based login for seeded users and protect lead mutation routes.
Acceptance criteria:
- Passwords are hashed.
- JWT secret is read from environment variables.
- Token handling is explained and security trade-offs are documented.
- Unauthenticated requests receive HTTP 401.
- Do not hardcode secrets.

## Suggested follow-up changes
After the main task, interviewer can add one surprise requirement:
- Sort leads by newest or oldest.
- Add a "high priority" flag.
- Prevent deletion of converted leads.
- Add CSV export.
- Add a lead detail page.
- Add a bulk status update endpoint.
- Add optimistic UI updates and rollback on failure.

## Evaluation reminders
Assess project understanding, requirement clarification, implementation plan, prompt quality, code correctness, testing, security awareness, and ability to explain every significant change.
