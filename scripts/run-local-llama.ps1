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
$serverPort = 8081
$localApiKey = 'ap-agent-local'
$managedEnvironment = @(
    'LLAMA_CPP_BASE_URL',
    'LLAMA_CPP_API_KEY',
    'LLAMA_CPP_CHAT_MODEL',
    'AP_AGENT_AI_ENABLED',
    'AP_AGENT_AI_TIMEOUT_SECONDS',
    'SPRING_AI_MODEL_CHAT',
    'SPRING_AI_MODEL_EMBEDDING',
    'AP_AGENT_RAG_EMBEDDING_ENABLED'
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

    $repositoryRoot = Split-Path -Parent $PSScriptRoot
    $backendDirectory = Join-Path $repositoryRoot 'backend'
    $mavenWrapper = Join-Path $backendDirectory 'mvnw.cmd'
    if (-not (Test-Path -LiteralPath $mavenWrapper -PathType Leaf)) {
        throw 'Backend Maven wrapper not found at backend\mvnw.cmd.'
    }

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

    Write-Host 'Starting the Orion Qwen model through llama.cpp (CPU-only; no GPU offloading).'
    Write-Host "Endpoint: http://127.0.0.1:$serverPort/v1"
    Write-Host 'The model server will open in a separate console. Leave it open while the API runs.'
    $serverProcess = Start-Process -FilePath $serverPath -ArgumentList $argumentLine -WorkingDirectory $serverDirectory -PassThru

    $healthUrl = "http://127.0.0.1:$serverPort/health"
    $healthHeaders = @{ Authorization = "Bearer $localApiKey" }
    $deadline = [DateTime]::UtcNow.AddSeconds($ReadinessTimeoutSeconds)
    $ready = $false
    while ([DateTime]::UtcNow -lt $deadline) {
        if ($serverProcess.HasExited) {
            throw "llama-server exited during startup (exit code $($serverProcess.ExitCode)). Check the model path, server build, and adjacent DLLs."
        }
        try {
            $health = Invoke-WebRequest -Uri $healthUrl -Headers $healthHeaders -Method Get -TimeoutSec 2 -UseBasicParsing
            if ([int]$health.StatusCode -eq 200) {
                $ready = $true
                break
            }
        }
        catch {
            # The model is still loading or the local endpoint is not ready yet.
        }
        Start-Sleep -Milliseconds 250
    }
    if (-not $ready) {
        throw "llama-server did not become ready on port $serverPort within $ReadinessTimeoutSeconds seconds. Check whether the port is already in use."
    }

    [Environment]::SetEnvironmentVariable('LLAMA_CPP_BASE_URL', "http://127.0.0.1:$serverPort/v1", 'Process')
    [Environment]::SetEnvironmentVariable('LLAMA_CPP_API_KEY', $localApiKey, 'Process')
    [Environment]::SetEnvironmentVariable('LLAMA_CPP_CHAT_MODEL', $ModelAlias, 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_AI_ENABLED', 'true', 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_AI_TIMEOUT_SECONDS', [string]$AiTimeoutSeconds, 'Process')
    [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_CHAT', 'openai', 'Process')
    [Environment]::SetEnvironmentVariable('SPRING_AI_MODEL_EMBEDDING', 'none', 'Process')
    [Environment]::SetEnvironmentVariable('AP_AGENT_RAG_EMBEDDING_ENABLED', 'false', 'Process')

    Write-Host 'Qwen is ready. Starting the AP backend with local AI enabled (lexical policy search; no BGE sidecar).'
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
    Write-Warning "Local Qwen run failed at script line ${failedLine}: $($_.Exception.Message)"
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
