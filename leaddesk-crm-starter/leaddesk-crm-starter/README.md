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
- View CRM dashboard summary
- List leads
- Search leads by name, email, or company
- Create a lead
- Edit a lead
- Delete a lead
- Change lead status
- Assign and reassign a lead to a sales representative
- Seed sample leads

## Suggested interview task
Give students the `TASKS.md` file separately or choose one task from it. Do not tell them to implement every task in a single prompt.

## Important
This is an educational starter, not production-ready software. It intentionally omits authentication, authorization, audit logging, rate limiting, comprehensive validation, and production deployment hardening. It includes a small unit suite for lead assignment, but no full database integration suite. Use only disposable test data; never use real customer data or production credentials.
