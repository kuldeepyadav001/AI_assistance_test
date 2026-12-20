# Local Run Checklist

## 1. Requirements

- Java 21, Git, Node.js + npm.
- MongoDB only if you want persistent local cases.
- Optional Windows AI: a compatible `llama-server` binary and local Qwen GGUF. BGE GGUF is optional for embeddings; neither model nor server is bundled.
- Synthetic data only. Never connect production finance systems or read/use `server/.env`.

## 2. Pull and start the basic demo (recommended first)

From the repository root:

```bash
git pull origin main
```

**Terminal 1 — API**

Windows PowerShell:

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

macOS/Linux:

```bash
cd backend && ./mvnw spring-boot:run
```

The default `sandbox` profile needs no MongoDB or model server. It uses in-memory cases on port `8080`; cases reset when the API stops.

**Terminal 2 — UI**

```bash
cd frontend
npm install
npm run dev
```

Open **http://localhost:5173**. Sign in using the local requester/reviewer demo credentials listed in `README.md`. App login is needed for protected actions; it is separate from Git authentication. AI is off in this basic run.

## 3. Optional: persistent local MongoDB

Start MongoDB on `127.0.0.1:27017`. For an editable local config file:

```powershell
Copy-Item .\backend\application-local.properties.example .\backend\application-local.properties
notepad .\backend\application-local.properties
# Replace both demo-password placeholders and REPLACE_WITH_BASE64_SECRET.
$env:SPRING_PROFILES_ACTIVE = 'local'
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

The real `application-local.properties` is ignored by Git. It holds the Mongo URI, requester/reviewer passwords, and JWT secret. The corresponding environment-variable names are `SPRING_DATA_MONGODB_URI`, `AP_AGENT_REQUESTER_PASSWORD`, `AP_AGENT_REVIEWER_PASSWORD`, and `AP_AGENT_JWT_SECRET`. Do not point integration tests at `ap_agent_demo`; they use `ap_agent_demo_mongo_test`.

## 4. Optional: local Windows AI

Stop any API already using port `8080`. The launcher sets up the model endpoint and starts the backend; the Mongo properties file does **not** set model paths.

Default Orion locations it expects:

- Server: `<OrionRepo>\src-tauri\binaries\llama-server-x86_64-pc-windows-msvc.exe`
- Qwen GGUF: `%APPDATA%\orion\models\qwen2.5-3b-instruct-q4_k_m.gguf`
- Optional BGE GGUF: `%APPDATA%\orion\models\bge-small-en-v1.5-q8_0.gguf`

If Qwen is at the default model path, run from the repository root:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\run-local-llama.ps1 `
  -OrionRepo 'C:\path\to\Orion'
```

If either path is different, pass the actual paths explicitly:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\run-local-llama.ps1 `
  -LlamaServerExe 'C:\path\to\llama-server.exe' `
  -ModelPath 'C:\path\to\qwen2.5-3b-instruct-q4_k_m.gguf'
```

For BGE, add `-EnablePolicyEmbeddings -EmbeddingModelPath 'C:\path\to\bge-small-en-v1.5-q8_0.gguf'`. CPU is the default. **This project launches llama.cpp `llama-server`, not Ollama; no Ollama-specific setup is currently present.** Live Windows model/GPU behavior is not yet verified; follow `PHASE4_DEVICE_VERIFICATION.md`.

## 5. Verify

```powershell
# Backend tests
Set-Location .\backend
.\mvnw.cmd -q clean test

# In another terminal, frontend build
Set-Location .\frontend
npm run build
```

“Approve for next step” records a human review only; nothing is posted or paid. More detail: `README.md` and `PHASE4_DEVICE_VERIFICATION.md`.
