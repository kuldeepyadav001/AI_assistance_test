# LeadDesk CRM — AI-Assisted Development Starter

A small existing MERN-style CRM codebase for timed coding exercises. It includes a working leads dashboard, basic lead CRUD, search, summary cards, seed data, and a React/Vite frontend.

## Stack
- React + Vite
- Node.js + Express
- MongoDB + Mongoose

## Requirements
- Node.js 20+
- MongoDB running locally, or a MongoDB connection string

## Run it

### 1. Backend
```bash
cd server
cp .env.example .env
npm install
npm run seed
npm run dev
```
Backend: `http://localhost:5000`

### 2. Frontend (new terminal)
```bash
cd client
npm install
npm run dev
```
Frontend: `http://localhost:5173`

The Vite development server proxies `/api` requests to the backend.

## Existing functionality
- View CRM dashboard summary
- List leads
- Search leads by name, email, or company
- Create a lead
- Edit a lead
- Delete a lead
- Change lead status
- Seed sample leads

## Suggested interview task
Give students the `TASKS.md` file separately or choose one task from it. Do not tell them to implement every task in a single prompt.

## Important
This is an educational starter, not production-ready software. It intentionally omits authentication, authorization, audit logging, rate limiting, robust validation, automated tests, and production deployment hardening. Students should not use real customer data or production credentials.
