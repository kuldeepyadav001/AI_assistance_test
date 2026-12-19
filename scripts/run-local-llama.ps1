[CmdletBinding()]
param(
    [string]$LlamaServerExe = $env:LLAMA_CPP_SERVER_EXE,
    [string]$OrionRepo = $env:ORION_REPO_ROOT,
    [string]$ModelPath = $env:LLAMA_CPP_MODEL_PATH,
    [string]$ModelAlias = 'qwen2.5-3b-instruct-q4_k_m',
    [switch]$EnablePolicyEmbeddings,
    [string]$EmbeddingServerExe = $env:LLAMA_CPP_EMBEDDING_SERVER_EXE,
    [string]$EmbeddingModelPath = $env:LLAMA_CPP_EMBEDDING_MODEL_PATH,
    [string]$EmbeddingModelAlias = 'bge-small-en-v1.5-q8_0',
    [ValidateRange(1024, 32768)]
    [int]$ContextTokens = 4096,
    [ValidateRange(1, 128)]
    [int]$Threads = 2,
    [ValidateRange(0, 99)]
    [int]$GpuLayers = 0,
    [ValidateRange(1, 120)]
    [int]$AiTimeoutSeconds = 120,
    [ValidateRange(15, 600)]
    [int]$ReadinessTimeoutSeconds = 180
)

$ErrorActionPreference = 'Stop'
$serverProcess = $null
$embeddingProcess = $null
$backendExitCode = 0
$managedEnvironment = @(
    'LLAMA_CPP_BASE_URL',
    'LLAMA_CPP_API_KEY',
    'LLAMA_CPP_CHAT_MODEL',
    'AP_AGENT_AI_ENABLED',
    'AP_AGENT_AI_TIMEOUT_SECONDS',
    'SPRING_AI_MODEL_CHAT',
    'LLAMA_CPP_EMBEDDING_BASE_URL',
    'LLAMA_CPP_EMBEDDING_API_KEY',
    'LLAMA_CPP_EMBEDDING_MODEL',
    'AP_AGENT_RAG_EMBEDDING_ENABLED',
    'SPRING_AI_MODEL_EMBEDDING'
)
$previousEnvironment = @{}
foreach ($name in $managedEnvironment) {
    $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

function ConvertTo-WindowsArgument([string]$Value) {
    if ($Value -match '[\s"]') {
        return '"' + $Value.Replace('"', '\"') + '"'
    }
    return $Value
}

try {
    if ([string]::IsNullOrWhiteSpace($ModelPath)) {
        if (-not [string]::IsNullOrWhiteSpace($env:ORION_MODEL_PATH)) {
            $ModelPath = $env:ORION_MODEL_PATH
        }
        else {
            $ModelPath = Join-Path $env:APPDATA 'orion\models\qwen2.5-3b-instruct-q4_k_m.gguf'
        }
    }

    if ($EnablePolicyEmbeddings -and [string]::IsNullOrWhiteSpace($EmbeddingModelPath)) {
        if (-not [string]::IsNullOrWhiteSpace($env:ORION_EMBEDDING_MODEL_PATH)) {
            $EmbeddingModelPath = $env:ORION_EMBEDDING_MODEL_PATH
        }
        else {
            $EmbeddingModelPath = Join-Path $env:APPDATA 'orion\models\bge-small-en-v1.5-q8_0.gguf'
        }
    }

    if ([string]::IsNullOrWhiteSpace($LlamaServerExe)) {
        if ([string]::IsNullOrWhiteSpace($OrionRepo)) {
            throw 'Pass -OrionRepo or -LlamaServerExe. The llama-server binary is not committed to Orion.'
        }
        $LlamaServerExe = Join-Path $OrionRepo 'src-tauri\binaries\llama-server-x86_64-pc-windows-msvc.exe'
    }

    if (-not (Test-Path -LiteralPath $LlamaServerExe -PathType Leaf)) {
        throw "llama-server executable not found: $LlamaServerExe. Orion's setup docs require copying llama-server.exe and its adjacent DLLs into src-tauri\binaries."
    }
    if (-not (Test-Path -LiteralPath $ModelPath -PathType Leaf)) {
        throw "Qwen model file not found: $ModelPath"
    }

    $serverPath = (Resolve-Path -LiteralPath $LlamaServerExe).Path
    $resolvedModelPath = (Resolve-Path -LiteralPath $ModelPath).Path
    $serverDirectory = Split-Path -LiteralPath $serverPath -Parent
    $resolvedEmbeddingServerPath = $serverPath
    $resolvedEmbeddingModelPath = $null
    $embeddingServerDirectory = $null
    if ($EnablePolicyEmbeddings) {
        if (-not [string]::IsNullOrWhiteSpace($EmbeddingServerExe)) {
            if (-not (Test-Path -LiteralPath $EmbeddingServerExe -PathType Leaf)) {
                throw "Embedding llama-server executable not found: $EmbeddingServerExe"
            }
            $resolvedEmbeddingServerPath = (Resolve-Path -LiteralPath $EmbeddingServerExe).Path
        }
        if (-not (Test-Path -LiteralPath $EmbeddingModelPath -PathType Leaf)) {
            throw "BGE embedding model file not found: $EmbeddingModelPath. Pass -EmbeddingModelPath or set ORION_EMBEDDING_MODEL_PATH."
        }
        $resolvedEmbeddingModelPath = (Resolve-Path -LiteralPath $EmbeddingModelPath).Path
        $embeddingServerDirectory = Split-Path -LiteralPath $resolvedEmbeddingServerPath -Parent
    }
    $repositoryRoot = Split-Path -Parent $PSScriptRoot
    $backendDirectory = Join-Path $repositoryRoot 'backend'
    $mavenWrapper = Join-Path $backendDirectory 'mvnw.cmd'
    if (-not (Test-Path -LiteralPath $mavenWrapper -PathType Leaf)) {
        throw 'The backend Maven wrapper was not found under backend\mvnw.cmd.'
    }

    if ($GpuLayers -gt 0) {
        Write-Host 'Checking the selected llama-server binary for an accessible GPU/device backend...'
        $probeId = [Guid]::NewGuid().ToString('N')
        $probeStdOut = Join-Path ([System.IO.Path]::GetTempPath()) "llama-devices-$probeId.out"
        $probeStdErr = Join-Path ([System.IO.Path]::GetTempPath()) "llama-devices-$probeId.err"
        $probeProcess = $null
        try {
            $probeProcess = Start-Process -FilePath $serverPath -ArgumentList '--list-devices' `
                -WorkingDirectory $serverDirectory -PassThru -NoNewWindow `
                -RedirectStandardOutput $probeStdOut -RedirectStandardError $probeStdErr
            if (-not $probeProcess.WaitForExit(8000)) {
                try {
                    $probeProcess.Kill()
                    [void]$probeProcess.WaitForExit(3000)
                } catch { }
                throw 'The --list-devices probe timed out.'
            }
            if ($probeProcess.ExitCode -ne 0) {
                throw "The --list-devices probe exited with code $($probeProcess.ExitCode)."
            }

            $deviceText = ''
            if (Test-Path -LiteralPath $probeStdOut) {
                $deviceText += Get-Content -LiteralPath $probeStdOut -Raw
            }
            if (Test-Path -LiteralPath $probeStdErr) {
                $deviceText += "`n" + (Get-Content -LiteralPath $probeStdErr -Raw)
            }
            $header = [regex]::Match($deviceText, '(?im)^[ \t]*Available devices:[ \t]*\r?$')
            $reportedDevice = $null
            if ($header.Success) {
                $afterHeader = $deviceText.Substring($header.Index + $header.Length)
                foreach ($line in ($afterHeader -split '\r?\n')) {
                    $candidate = $line.Trim()
                    if ($candidate -and -not $candidate.EndsWith(':') -and -not $candidate.StartsWith('Available devices')) {
                        $reportedDevice = $candidate
                        break
                    }
                }
            }
            if (-not $reportedDevice) {
                throw 'The selected binary did not report an accessible offload device.'
            }
            Write-Host "llama-server reports an available device: $reportedDevice"
        }
        catch {
            Write-Warning "GPU offload was requested but could not be verified ($($_.Exception.Message)); continuing CPU-only with -ngl 0."
            $GpuLayers = 0
        }
        finally {
            if ($probeProcess -and -not $probeProcess.HasExited) {
                try {
                    $probeProcess.Kill()
                    [void]$probeProcess.WaitForExit(3000)
                } catch { }
            }
            Remove-Item -LiteralPath $probeStdOut, $probeStdErr -Force -ErrorAction SilentlyContinue
        }
    }
    else {
        Write-Host 'GPU offload is disabled; using CPU-only inference (-ngl 0).'
    }

    # Match Orion's loopback-only, ephemeral-port, fresh-bearer-token pattern.
    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
    try {
        $listener.Start()
        $port = [int]$listener.LocalEndpoint.Port
    }
    finally {
        $listener.Stop()
    }

    $randomBytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($randomBytes)
    }
    finally {
        $rng.Dispose()
    }
    $token = -join ($randomBytes | ForEach-Object { $_.ToString('x2') })

    $serverArguments = @(
        '--model', $resolvedModelPath,
        '--alias', $ModelAlias,
        '--host', '127.0.0.1',
        '--port', [string]$port,
        '--api-key', $token,
        '--jinja',
        '--ctx-size', [string]$ContextTokens,
        '--threads', [string]$Threads,
        '--batch-size', '512',
        '--ubatch-size', '128',
        '-ngl', [string]$GpuLayers
    )
    $argumentLine = [string]::Join(' ', @($serverArguments | ForEach-Object { ConvertTo-WindowsArgument ([string]$_) }))

    Write-Host "Starting llama-server on 127.0.0.1:$port with alias '$ModelAlias' (context $ContextTokens, threads $Threads, GPU layers $GpuLayers)."
    Write-Host 'The per-run bearer token is ephemeral and will not be printed or written to a file.'
    $serverProcess = Start-Process -FilePath $serverPath -ArgumentList $argumentLine -WorkingDirectory $serverDirectory -PassThru -NoNewWindow

    $healthUrl = "http://127.0.0.1:$port/health"
    $healthHeaders = @{ Authorization = "Bearer $token" }
    $deadline = [DateTime]::UtcNow.AddSeconds($ReadinessTimeoutSeconds)
    $ready = $false
    while ([DateTime]::UtcNow -lt $deadline) {
        if ($serverProcess.HasExited) {
            throw "llama-server exited during startup (exit code $($serverProcess.ExitCode)). Check the model path, the server build, and the DLLs beside the executable."
        }
        try {
            $health = Invoke-WebRequest -Uri $healthUrl -Headers $healthHeaders -Method Get -TimeoutSec 2 -UseBasicParsing
            if ([int]$health.StatusCode -eq 200) {
                $ready = $true
                break
            }
        }
        catch {
            # Connection refused and HTTP 503 both mean the model is still loading.
        }
        Start-Sleep -Milliseconds 250
    }
    if (-not $ready) {
        throw "llama-server did not become ready within $ReadinessTimeoutSeconds seconds."
    }

    $embeddingToken = $null
    if ($EnablePolicyEmbeddings) {
        $embeddingListener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
        try {
            $embeddingListener.Start()
            $embeddingPort = [int]$embeddingListener.LocalEndpoint.Port
        }
        finally {
            $embeddingListener.Stop()
        }

        $embeddingRandomBytes = New-Object byte[] 32
        $embeddingRng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $embeddingRng.GetBytes($embeddingRandomBytes)
        }
        finally {
            $embeddingRng.Dispose()
        }
        $embeddingToken = -join ($embeddingRandomBytes | ForEach-Object { $_.ToString('x2') })
        $embeddingArguments = @(
            '--model', $resolvedEmbeddingModelPath,
            '--alias', $EmbeddingModelAlias,
            '--host', '127.0.0.1',
            '--port', [string]$embeddingPort,
            '--api-key', $embeddingToken,
            '--ctx-size', [string]$ContextTokens,
            '--threads', [string]$Threads,
            '--batch-size', '512',
            '--ubatch-size', '128',
            '--embedding',
            '--pooling', 'mean'
        )
        $embeddingArgumentLine = [string]::Join(' ', @($embeddingArguments | ForEach-Object { ConvertTo-WindowsArgument ([string]$_) }))
        Write-Host "Starting optional BGE embedding sidecar on 127.0.0.1:$embeddingPort with alias '$EmbeddingModelAlias'."
        Write-Host 'The embedding sidecar uses a separate per-run bearer token which will not be printed or written to a file.'
        $embeddingProcess = Start-Process -FilePath $resolvedEmbeddingServerPath -ArgumentList $embeddingArgumentLine `
            -WorkingDirectory $embeddingServerDirectory -PassThru -NoNewWindow

        $embeddingHealthUrl = "http://127.0.0.1:$embeddingPort/health"
        $embeddingHealthHeaders = @{ Authorization = "Bearer $embeddingToken" }
        $embeddingDeadline = [DateTime]::UtcNow.AddSeconds($ReadinessTimeoutSeconds)
        $embeddingReady = $false
        while ([DateTime]::UtcNow -lt $embeddingDeadline) {
            if ($embeddingProcess.HasExited) {
                throw "The BGE embedding llama-server exited during startup (exit code $($embeddingProcess.ExitCode)). Check that the selected build supports --embedding and that the model file is valid."
            }
            try {
                $embeddingHealth = Invoke-WebRequest -Uri $embeddingHealthUrl -Headers $embeddingHealthHeaders `
                    -Method Get -TimeoutSec 2 -UseBasicParsing
                if ([int]$embeddingHealth.StatusCode -eq 200) {
                    $embeddingReady = $true
                    break
                }
            }
            catch {
                # Connection refused and HTTP 503 both mean the model is still loading.
            }
            Start-Sleep -Milliseconds 250
        }
        if (-not $embeddingReady) {
            throw "BGE embedding llama-server did not become ready within $ReadinessTimeoutSeconds seconds."
        }
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_EMBEDDING_BASE_URL', "http://127.0.0.1:$embeddingPort/v1", 'Process')
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_EMBEDDING_API_KEY', $embeddingToken, 'Process')
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_EMBEDDING_MODEL', $EmbeddingModelAlias, 'Process')
        [Environment]::SetEnvironmentVariable('AP_AGENT_RAG_EMBEDDING_ENABLED', 'true', 'Process')
        [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_EMBEDDING', 'openai', 'Process')
        Write-Host 'BGE sidecar is ready. The backend will build/reuse a versioned Mongo policy embedding index and fail closed if embedding retrieval fails.'
    }
    else {
        [Environment]::SetEnvironmentVariable('AP_AGENT_RAG_EMBEDDING_ENABLED', 'false', 'Process')
        [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_EMBEDDING', 'none', 'Process')
        Write-Host 'Policy embeddings are disabled. The checked-in synthetic corpus uses deterministic lexical retrieval.'
    }

    [Environment]::SetEnvironmentVariable('LLAMA_CPP_BASE_URL', "http://127.0.0.1:$port/v1", 'Process')
    [Environment]::SetEnvironmentVariable('LLAMA_CPP_API_KEY', $token, 'Process')
    [Environment]::SetEnvironmentVariable('LLAMA_CPP_CHAT_MODEL', $ModelAlias, 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_AI_ENABLED', 'true', 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_AI_TIMEOUT_SECONDS', [string]$AiTimeoutSeconds, 'Process')
    [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_CHAT', 'openai', 'Process')

    Write-Host 'llama-server is ready. Starting the AP agent backend with local AI enabled.'
    Push-Location $backendDirectory
    try {
        & .\mvnw.cmd spring-boot:run
        $backendExitCode = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
}
catch {
    Write-Warning "Local llama.cpp run failed: $($_.Exception.Message)"
    $backendExitCode = 1
}
finally {
    if ($embeddingProcess -and -not $embeddingProcess.HasExited) {
        try {
            $embeddingProcess.Kill()
            [void]$embeddingProcess.WaitForExit(5000)
        }
        catch {
            Write-Warning 'Could not stop the BGE embedding llama-server child process cleanly.'
        }
    }
    if ($serverProcess -and -not $serverProcess.HasExited) {
        try {
            $serverProcess.Kill()
            [void]$serverProcess.WaitForExit(5000)
        }
        catch {
            Write-Warning 'Could not stop the llama-server child process cleanly.'
        }
    }
    foreach ($name in $managedEnvironment) {
        [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process')
    }
}

exit $backendExitCode
