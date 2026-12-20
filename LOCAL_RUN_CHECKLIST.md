# Local Run Checklist — AP App + Orion Qwen

This is the short run path for the synthetic AP app. It uses **only Orion's Qwen model via `llama-server`**. The launcher is CPU-only; GPU offloading and BGE embeddings are not part of this run. Do not use real finance data or `server/.env`.

## 1. Start the Qwen-backed API

Requirements: Java 21, Node.js/npm for the UI, the Orion `llama-server` executable, and the Qwen GGUF. Defaults expected by the launcher:

- Server: `<OrionRepo>\src-tauri\binaries\llama-server-x86_64-pc-windows-msvc.exe`
- Model: `%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf`

**For Mongo persistence:** create the ignored `backend\application-local.properties` as described in `README.md`. In the same PowerShell window that will launch the API, verify Mongo and select the local profile:

```powershell
mongosh "mongodb://127.0.0.1:27017/admin" --quiet --eval "db.runCommand({ ping: 1 })"
$env:SPRING_PROFILES_ACTIVE = 'local'
```

Without the profile setting, the safe default is the in-memory `sandbox` profile.

Stop any existing AP backend first (Ctrl+C in its terminal). From the AP repository root, run in PowerShell:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-local-llama.ps1 `
  -OrionRepo 'C:\path\to\your\Orion'
```

Replace `C:\path\to\your\Orion` with the actual Orion repository folder. If your model file is elsewhere, add `-ModelPath 'C:\actual\path\to\qwen.gguf'`.

Every launcher run tries to start Qwen with CPU-only inference on a fresh loopback port; its health check determines whether the backend starts with AI enabled or disabled. It also creates a fresh per-run bearer token; the token is not printed or written to a file. If Qwen passes the check, the backend starts with AI enabled. If Qwen is missing or does not respond, the backend still starts with AI disabled; deterministic checks and human review continue to work. If Qwen stops responding after startup, that AI request reports unavailable, but case checks and status remain unchanged; restart the launcher to try again. The default profile is `sandbox` unless you selected another Spring profile. Leave the model-server window and API terminal open.

## 2. Start the UI

In a second PowerShell terminal, from the AP repository root:

```powershell
Set-Location .\frontend
npm install
npm run dev
```

Open **http://localhost:5173** and sign in with the synthetic requester/reviewer credentials in `README.md`. The Qwen-backed explanation/chat calls go through the AP backend; the browser does not call the model directly.

## 3. Quick checks

- With `SPRING_PROFILES_ACTIVE=local`, create a synthetic case, restart the API, and confirm the case remains. Without it, `sandbox` data resets on restart.
- When Qwen passes its startup check, an explanation request should return a run. If startup falls back to no-AI mode, verify the deterministic checks and human-review workflow remain available.
- Stop the API with Ctrl+C in the launcher terminal. The launcher stops only the Qwen process it started; it leaves other model processes alone.
- Backend tests: `Set-Location .\backend; .\mvnw.cmd -q clean test`
- Frontend build: `Set-Location .\frontend; npm run build`

BGE/RAG evaluation and PDF preview remain separate optional project capabilities; neither is required to start or demonstrate the Qwen-backed AP workflow. See `README.md` for project boundaries and `BACKEND_STRUCTURE.md` for the package map.
