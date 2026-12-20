[CmdletBinding()]
param(
    [string]$LlamaServerExe = $env:LLAMA_CPP_SERVER_EXE,
    [string]$OrionRepo = $env:ORION_REPO_ROOT,
    [string]$ModelPath = $env:LLAMA_CPP_MODEL_PATH,
    [string]$ModelAlias = 'qwen2.5-3b-instruct-q4_k_m',
    [ValidateRange(1024, 32768)]
    [int]$ContextTokens = 4096,
    [ValidateRange(1, 128)]
    [int]$Threads = 2,
    [ValidateRange(1, 120)]
    [int]$AiTimeoutSeconds = 120,
    [ValidateRange(15, 600)]
    [int]$ReadinessTimeoutSeconds = 180
)

$ErrorActionPreference = 'Stop'
$serverProcess = $null
$backendExitCode = 0
$serverPort = $null
$localApiKey = $null
$aiAvailable = $false
$managedEnvironment = @(
    'LLAMA_CPP_BASE_URL',
    'LLAMA_CPP_API_KEY',
    'LLAMA_CPP_CHAT_MODEL',
    'AP_AGENT_AI_ENABLED',
    'AP_AGENT_AI_TIMEOUT_SECONDS',
    'SPRING_AI_MODEL_CHAT',
    'SPRING_AI_MODEL_EMBEDDING',
    'AP_AGENT_RAG_EMBEDDING_ENABLED',
    'SPRING_PROFILES_ACTIVE'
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

$repositoryRoot = Split-Path -Parent $PSScriptRoot
$backendDirectory = Join-Path $repositoryRoot 'backend'
$mavenWrapper = Join-Path $backendDirectory 'mvnw.cmd'

try {
    if (-not (Test-Path -LiteralPath $mavenWrapper -PathType Leaf)) {
        throw 'Backend Maven wrapper not found at backend\mvnw.cmd.'
    }

    # Try Qwen on every launcher run. If it is missing or does not become healthy,
    # continue with the deterministic AP workflow and turn AI off for this backend.
    try {
        if ([string]::IsNullOrWhiteSpace($ModelPath)) {
            if (-not [string]::IsNullOrWhiteSpace($env:ORION_MODEL_PATH)) {
                $ModelPath = $env:ORION_MODEL_PATH
            }
            else {
                $ModelPath = Join-Path $env:APPDATA 'orion\models\qwen2.5-3b-instruct-q4_k_m.gguf'
            }
        }

        if ([string]::IsNullOrWhiteSpace($LlamaServerExe)) {
            if ([string]::IsNullOrWhiteSpace($OrionRepo)) {
                throw 'Pass -OrionRepo or -LlamaServerExe.'
            }
            $LlamaServerExe = Join-Path $OrionRepo 'src-tauri\binaries\llama-server-x86_64-pc-windows-msvc.exe'
        }

        if (-not (Test-Path -LiteralPath $LlamaServerExe -PathType Leaf)) {
            throw "llama-server executable not found: $LlamaServerExe"
        }
        if (-not (Test-Path -LiteralPath $ModelPath -PathType Leaf)) {
            throw "Qwen model file not found: $ModelPath"
        }

        $serverPath = (Resolve-Path -LiteralPath $LlamaServerExe).Path
        $resolvedModelPath = (Resolve-Path -LiteralPath $ModelPath).Path
        $serverDirectory = [System.IO.Path]::GetDirectoryName($serverPath)

        # Use a fresh loopback port and cryptographically random API key for every run.
        $portProbe = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
        try {
            $portProbe.Start()
            $serverPort = [int]$portProbe.LocalEndpoint.Port
        }
        finally {
            $portProbe.Stop()
        }

        $randomBytes = New-Object byte[] 32
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $rng.GetBytes($randomBytes)
        }
        finally {
            $rng.Dispose()
        }
        $localApiKey = -join ($randomBytes | ForEach-Object { $_.ToString('x2') })

        $serverArguments = @(
            '--model', $resolvedModelPath,
            '--alias', $ModelAlias,
            '--host', '127.0.0.1',
            '--port', [string]$serverPort,
            '--api-key', $localApiKey,
            '--jinja',
            '--ctx-size', [string]$ContextTokens,
            '--threads', [string]$Threads,
            '-ngl', '0'
        )
        $argumentLine = [string]::Join(' ', @($serverArguments | ForEach-Object { ConvertTo-WindowsArgument ([string]$_) }))

        Write-Host "Starting Qwen on 127.0.0.1:$serverPort through llama.cpp (CPU-only; no GPU offloading)."
        Write-Host 'The per-run bearer token is ephemeral and will not be printed or written to a file.'
        Write-Host 'The model server will open in a separate console. Leave it open while the API runs.'
        $serverProcess = Start-Process -FilePath $serverPath -ArgumentList $argumentLine -WorkingDirectory $serverDirectory -PassThru

        $healthUrl = "http://127.0.0.1:$serverPort/health"
        $healthHeaders = @{ Authorization = "Bearer $localApiKey" }
        $deadline = [DateTime]::UtcNow.AddSeconds($ReadinessTimeoutSeconds)
        while ([DateTime]::UtcNow -lt $deadline) {
            if ($serverProcess.HasExited) {
                throw "llama-server exited during startup (exit code $($serverProcess.ExitCode)). Check the model path, server build, and adjacent DLLs."
            }
            try {
                $health = Invoke-WebRequest -Uri $healthUrl -Headers $healthHeaders -Method Get -TimeoutSec 2 -UseBasicParsing
                if ([int]$health.StatusCode -eq 200) {
                    $aiAvailable = $true
                    break
                }
            }
            catch {
                # The model is still loading or the local endpoint is not ready yet.
            }
            Start-Sleep -Milliseconds 250
        }
        if (-not $aiAvailable) {
            throw "llama-server did not become ready on port $serverPort within $ReadinessTimeoutSeconds seconds. Check whether the port is already in use."
        }
    }
    catch {
        $failedLine = $_.InvocationInfo.ScriptLineNumber
        Write-Warning "Qwen did not become available at startup (script line ${failedLine}): $($_.Exception.Message)"
        Write-Warning 'Starting the AP backend in no-AI mode. Deterministic checks and human review remain available.'
        if ($serverProcess -and -not $serverProcess.HasExited) {
            try {
                $serverProcess.Kill()
                [void]$serverProcess.WaitForExit(5000)
            }
            catch { }
        }
        $serverProcess = $null
        $aiAvailable = $false
    }

    if ($aiAvailable) {
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_BASE_URL', "http://127.0.0.1:$serverPort/v1", 'Process')
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_API_KEY', $localApiKey, 'Process')
        [Environment]::SetEnvironmentVariable('LLAMA_CPP_CHAT_MODEL', $ModelAlias, 'Process')
        [Environment]::SetEnvironmentVariable('AP_AGENT_AI_ENABLED', 'true', 'Process')
        [Environment]::SetEnvironmentVariable('AP_AGENT_AI_TIMEOUT_SECONDS', [string]$AiTimeoutSeconds, 'Process')
        [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_CHAT', 'openai', 'Process')
        Write-Host 'Qwen passed its startup check. Starting the AP backend with AI enabled; policy search remains lexical.'
    }
    else {
        [Environment]::SetEnvironmentVariable('AP_AGENT_AI_ENABLED', 'false', 'Process')
        [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_CHAT', 'none', 'Process')
        Write-Host 'Starting the AP backend without AI. The app and deterministic workflow will still run.'
    }
    [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_EMBEDDING', 'none', 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_RAG_EMBEDDING_ENABLED', 'false', 'Process')

    # This is the local-AI launcher, so default to durable local storage unless
    # the caller explicitly selected another profile. Plain spring-boot:run
    # remains the safe in-memory sandbox with AI disabled.
    $activeProfile = [Environment]::GetEnvironmentVariable('SPRING_PROFILES_ACTIVE', 'Process')
    if ([string]::IsNullOrWhiteSpace($activeProfile)) {
        $activeProfile = 'local'
        [Environment]::SetEnvironmentVariable('SPRING_PROFILES_ACTIVE', $activeProfile, 'Process')
        Write-Host 'No Spring profile was selected; this launcher defaults to local MongoDB (ap_agent_demo).'
    }
    else {
        Write-Host "Starting the backend with explicitly selected Spring profile '$activeProfile'."
    }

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
    $failedLine = $_.InvocationInfo.ScriptLineNumber
    Write-Warning "AP backend startup failed at script line ${failedLine}: $($_.Exception.Message)"
    if ($_.InvocationInfo.Line) {
        Write-Host "Failed command: $($_.InvocationInfo.Line)"
    }
    $backendExitCode = 1
}
finally {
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
