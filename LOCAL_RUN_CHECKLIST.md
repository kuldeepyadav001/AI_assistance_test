# Local Run Checklist — AP App + Orion Qwen

This is the short run path for the synthetic AP app. It uses **only Orion's Qwen model via `llama-server`**. The launcher is CPU-only; GPU offloading and BGE embeddings are not part of this run. Do not use real finance data or `server/.env`.

## 1. Start the Qwen-backed API

Requirements: Java 21, Node.js/npm for the UI, the Orion `llama-server` executable, and the Qwen GGUF. Defaults expected by the launcher:

- Server: `<OrionRepo>\src-tauri\binaries\llama-server-x86_64-pc-windows-msvc.exe`
- Model: `%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf`

Stop any existing AP backend first (Ctrl+C in its terminal). From the AP repository root, run in PowerShell:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-local-llama.ps1 `
  -OrionRepo 'C:\path\to\your\Orion'
```

Replace `C:\path\to\your\Orion` with the actual Orion repository folder. If your model file is elsewhere, add `-ModelPath 'C:\actual\path\to\qwen.gguf'`.

The script starts Qwen on `127.0.0.1:8081` with CPU-only inference, enables AI for the backend it launches, and uses the default `sandbox` profile unless you selected another Spring profile. Leave the model-server window and API terminal open. A successful startup says Qwen is ready and the backend is starting. If it fails, the launcher prints the failing script line and command.

## 2. Start the UI

In a second PowerShell terminal, from the AP repository root:

```powershell
Set-Location .\frontend
npm install
npm run dev
```

Open **http://localhost:5173** and sign in with the synthetic requester/reviewer credentials in `README.md`. The Qwen-backed explanation/chat calls go through the AP backend; the browser does not call the model directly.

## 3. Optional: persistent local MongoDB

Not needed for the first run. The default `sandbox` profile keeps cases in memory. For persistence, start MongoDB and follow the `application-local.properties` instructions in `README.md`; set `SPRING_PROFILES_ACTIVE=local` in the same terminal that starts the launcher. The local file is Git-ignored. Keep the test database `ap_agent_demo_mongo_test` separate from `ap_agent_demo`.

## 4. Quick checks

- Explain on a synthetic case should return a run, not `AI_DISABLED`.
- Stop the API and model by pressing Ctrl+C in the launcher terminal; the launcher cleans up its model process.
- Backend tests: `Set-Location .\backend; .\mvnw.cmd -q clean test`
- Frontend build: `Set-Location .\frontend; npm run build`

BGE/RAG evaluation and PDF preview remain separate optional project capabilities; neither is required to start or demonstrate the Qwen-backed AP workflow. See `README.md` for project boundaries and `BACKEND_STRUCTURE.md` for the package map.
