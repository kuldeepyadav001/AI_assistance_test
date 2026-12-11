# LeadDesk CRM — AI-Assisted Development Starter

A small existing MERN-style CRM codebase for timed coding exercises. It includes a working leads dashboard, basic lead CRUD, search, summary cards, seed data, and a React/Vite frontend.

## Stack
- React + Vite
- Node.js + Express
- MongoDB + Mongoose

## Requirements
- Node.js 20.19+
- MongoDB running locally, or a MongoDB Atlas connection string

## Run it (Windows PowerShell)

Use two PowerShell windows. In the backend window:

```powershell
Set-Location .\server
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Edit `server/.env` and set `MONGODB_URI` to your Atlas connection string and a dedicated **test database** name. Keep `.env` private—never commit or paste the URI into chat. Then run:

```powershell
npm ci
npm test
npm run dev
```

Backend: `http://localhost:5000`

In the second PowerShell window:

```powershell
Set-Location .\client
npm ci
npm run dev
```

Frontend: `http://localhost:5173`. The Vite development server proxies `/api` requests to the backend.

**Seed warning:** `npm run seed` deletes every lead in the configured database before inserting samples. Do not run it against an Atlas database containing any data you want to keep; create test leads through the UI instead.

## Existing functionality
- View dashboard analytics grouped by lead status and source, including conversion rate
- List leads
- Search leads by name, email, or company
- Create a lead
- Edit a lead
- Delete a lead
- Change lead status
- Assign and reassign a lead to a sales representative
- Add timestamped lead notes in an oldest-first activity timeline
- Filter by lead status and source, combined with text search
- Browse filtered results with server-side pagination
- Seed sample leads

## Leads API: filtering and pagination

`GET /api/leads` accepts optional `status`, `source`, and `search` filters, plus `page` and `limit` pagination parameters. Filters can be combined. Search matches lead name, email, or company, case-insensitively.

```text
GET /api/leads?status=Qualified&source=Referral&search=acme&page=2&limit=10
```

`page` defaults to `1`; `limit` defaults to `10` and may be at most `100`. Status and source must match the values in the lead schema. Invalid filters or pagination values return HTTP 400. Results are ordered newest first.

The response includes the matching page and counts across the full filtered result set:

```json
{
  "items": [],
  "page": 2,
  "limit": 10,
  "total": 23,
  "totalPages": 3
}
```

## Lead notes

`POST /api/leads/:id/notes` accepts a JSON body such as `{ "text": "Sent pricing details." }`. The server trims and rejects blank note text, stores each note on its lead with a `createdAt` timestamp, and returns the updated lead. Notes are displayed oldest-first. The endpoint appends with an atomic `$push` update so existing lead fields are not replaced.

## Duplicate lead emails

Lead creation trims and lowercases email addresses, checks for an existing email case-insensitively, and returns HTTP 409 with a useful message when one is found. This application-level check supports a friendly response, but simultaneous requests can both pass the check. A unique database index is the atomic protection against that race; it should use normalized email values (or a case-insensitive collation), and existing duplicates must be resolved before creating it. This exercise uses the application check and does not create a database index.

## Dashboard analytics

`GET /api/leads/summary` returns the existing headline counts plus `byStatus` and `bySource` arrays of `{ status/source, count }`, and a `conversionRate` percentage calculated by the server as `converted / total * 100`. With no leads, the rate is `0` and the dashboard shows an empty-state message instead of a chart with misleading values.

## Validation and API errors

Lead creation and updates validate trimmed name, email, and company values; email format and length; allowed status and source values; optional phone length; and assignee names. API errors use a consistent JSON shape: `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{ "field": "email", "message": "..." }] }`. `details` is included when field-specific feedback is available. The client displays these details near the form or action that failed.

## Suggested interview task
Give students the `TASKS.md` file separately or choose one task from it. Do not tell them to implement every task in a single prompt.

## Important
This is an educational starter, not production-ready software. It intentionally omits authentication, authorization, audit logging, rate limiting, comprehensive validation, and production deployment hardening. It includes a small unit suite for lead assignment, but no full database integration suite. Use only disposable test data; never use real customer data or production credentials.
