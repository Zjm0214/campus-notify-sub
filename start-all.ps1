# Campus Notify - start all services (Windows PowerShell 5+)
# Pre-flight checks only detect problems and print hints; nothing is installed, imported or modified.
$ErrorActionPreference = "SilentlyContinue"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

function Test-Port([int]$Port) {
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    return [bool]$conn
}

function Wait-Port([int]$Port, [int]$TimeoutSec) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-Port $Port) { return $true }
        Start-Sleep -Milliseconds 800
    }
    return $false
}

function Start-ServiceWindow([string]$Name, [string]$Dir, [string]$Script) {
    Write-Host "  -> launching $Name ..."
    Start-Process -FilePath "cmd.exe" `
        -ArgumentList "/k", "title $Name & call `"$Script`"" `
        -WorkingDirectory $Dir | Out-Null
}

function Write-Check([string]$Status, [string]$Message) {
    Write-Host ("  [{0,-4}] {1}" -f $Status, $Message)
}

function Get-EnvOrDefault([string]$Name, [string]$Default) {
    $value = [Environment]::GetEnvironmentVariable($Name)
    if ([string]::IsNullOrWhiteSpace($value)) { return $Default }
    return $value
}

# Returns: "no-client" | "unreachable" | table count (int)
function Get-MySqlTableCount([string]$DbHost, [int]$DbPort, [string]$DbUser, [string]$DbPassword, [string]$DbName) {
    $client = Get-Command mysql -ErrorAction SilentlyContinue
    if (-not $client) { return "no-client" }
    $sql = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DbName';"
    # Read-only probe, no import / no DDL
    $out = & $client.Source "-h$DbHost" "-P$DbPort" "-u$DbUser" "--password=$DbPassword" `
        "--connect-timeout=3" "-N" "-B" "-e" $sql 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $out) { return "unreachable" }
    $first = @($out)[0]
    $count = 0
    if ([int]::TryParse([string]$first, [ref]$count)) { return $count }
    return "unreachable"
}

function Test-AiPythonDependency([string]$RelativePython, [string]$Module) {
    $python = Join-Path $root $RelativePython
    if (-not (Test-Path $python)) {
        $found = Get-Command python -ErrorAction SilentlyContinue
        if (-not $found) { return "no-python" }
        $python = $found.Source
    }
    & $python -c "import $Module" > $null 2>&1
    if ($LASTEXITCODE -eq 0) { return "ok" }
    return "missing"
}

Write-Host "=================================================="
Write-Host " Campus Notify - start all services"
Write-Host "=================================================="

# ---------------------------------------------------------------- pre-flight
Write-Host ""
Write-Host " Pre-flight checks (detect only, nothing gets imported)"
Write-Host " ------------------------------------------------------"

# 1) sql/init.sql + database
$initSql = Join-Path $root "sql\init.sql"
if (Test-Path $initSql) {
    Write-Check "OK" "sql/init.sql found (schema source of truth, ddl-auto: none)"
} else {
    Write-Check "WARN" "sql/init.sql missing - MySQL mode cannot create tables, check the repository"
}

$dbHost = Get-EnvOrDefault "DB_HOST" "localhost"
$dbPortText = Get-EnvOrDefault "DB_PORT" "3306"
$dbName = Get-EnvOrDefault "DB_NAME" "campus_notify"
$dbUser = Get-EnvOrDefault "DB_USERNAME" "root"
$dbPass = Get-EnvOrDefault "DB_PASSWORD" "root"
$dbPort = 3306
if (-not [int]::TryParse($dbPortText, [ref]$dbPort)) { $dbPort = 3306 }

$tableCount = Get-MySqlTableCount $dbHost $dbPort $dbUser $dbPass $dbName
switch ($tableCount) {
    "no-client" {
        Write-Check "INFO" "mysql client not on PATH - cannot verify init.sql; MySQL mode needs it run manually"
    }
    "unreachable" {
        Write-Check "INFO" "MySQL ${dbHost}:${dbPort} not reachable with DB_* credentials - backend will use dev profile (H2)"
    }
    0 {
        Write-Check "WARN" "database '$dbName' exists but has 0 tables - run: mysql -u$dbUser -p < sql\init.sql"
    }
    default {
        Write-Check "OK" "MySQL ${dbHost}:${dbPort} reachable, '$dbName' has $tableCount tables"
    }
}

# 2) environment variables
$jwtSecret = [Environment]::GetEnvironmentVariable("JWT_SECRET")
if ([string]::IsNullOrWhiteSpace($jwtSecret)) {
    Write-Check "WARN" "JWT_SECRET not set - application default is used, MUST override before production"
} elseif ($jwtSecret.Length -lt 32) {
    Write-Check "WARN" "JWT_SECRET is shorter than 32 bytes - HS256 requires at least 32"
} else {
    Write-Check "OK" "JWT_SECRET is set ($($jwtSecret.Length) chars)"
}
if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable("DB_PASSWORD"))) {
    Write-Check "INFO" "DB_PASSWORD not set - default root/root credentials will be used (local demo only)"
}
$demo = [Environment]::GetEnvironmentVariable("DEMO_INIT_DATA")
if ([string]::IsNullOrWhiteSpace($demo)) {
    Write-Check "INFO" "DEMO_INIT_DATA not set - dev profile still seeds demo data; MySQL mode creates no account"
} elseif ($demo -eq "true") {
    Write-Check "OK" "DEMO_INIT_DATA=true - 5 demo accounts are seeded when the user table is empty"
} else {
    Write-Check "INFO" "DEMO_INIT_DATA=$demo - no demo account will be created"
}

# 3) AI model files
$modelDir = Join-Path $root "ai-service-python\models"
$cnnModel = Join-Path $modelDir "textcnn.onnx"
$vocabFile = Join-Path $modelDir "vocab.json"
$metricsFile = Join-Path $modelDir "metrics.json"
$importanceModel = Join-Path $modelDir "importance.onnx"

if ((Test-Path $cnnModel) -and (Test-Path $vocabFile)) {
    Write-Check "OK" "models/textcnn.onnx + vocab.json found (engine TextCNN-ONNX)"
} else {
    Write-Check "WARN" "textcnn.onnx or vocab.json missing - classifier falls back to keyword rules (rule-fallback)"
}
if (Test-Path $metricsFile) {
    Write-Check "OK" "models/metrics.json found (holdout accuracy 0.667, 5-fold 0.622 +/- 0.108)"
} else {
    Write-Check "INFO" "models/metrics.json missing - AI service recomputes holdout metrics on startup"
}
if (Test-Path $importanceModel) {
    Write-Check "OK" "models/importance.onnx found - importance switches to MLP-ONNX"
} else {
    Write-Check "INFO" "models/importance.onnx missing - importance uses heuristic-rule (expected default)"
}

# 4) onnxruntime inside the AI venv
$ortState = Test-AiPythonDependency "ai-service-python\.venv\Scripts\python.exe" "onnxruntime"
switch ($ortState) {
    "ok" {
        Write-Check "OK" "onnxruntime importable - ONNX inference available"
    }
    "missing" {
        Write-Check "WARN" "onnxruntime not importable - classifier falls back to rule-fallback; pip install -r requirements.txt"
    }
    default {
        Write-Check "WARN" "Python not found - AI service cannot start; install Python 3.10+"
    }
}

Write-Host ""
Write-Host " Note: this script starts the backend in dev profile (H2 file DB, auto schema)."
Write-Host "       For MySQL mode run sql\init.sql first, then start the backend with:"
Write-Host "       cd backend-springboot && mvnw.cmd spring-boot:run"
Write-Host ""

# ---------------------------------------------------------------- launch
if (Test-Port 8000) {
    Write-Host "[1/4] AI service already running on 8000, skip."
} else {
    Write-Host "[1/4] Starting AI service on 8000 ..."
    Start-ServiceWindow "Campus-AI" (Join-Path $root "ai-service-python") "start-ai.bat"
    if (-not (Wait-Port 8000 120)) {
        Write-Host "[WARN] AI service not ready after 120s, check the Campus-AI window."
    }
}

if (Test-Port 8080) {
    Write-Host "[2/4] Backend already running on 8080, skip."
} else {
    Write-Host "[2/4] Starting backend on 8080 ..."
    Start-ServiceWindow "Campus-Backend" (Join-Path $root "backend-springboot") "start-backend.bat"
    if (-not (Wait-Port 8080 120)) {
        Write-Host "[WARN] Backend not ready after 120s, check the Campus-Backend window."
    }
}

if (Test-Port 5173) {
    Write-Host "[3/4] Frontend already running on 5173, skip."
} else {
    Write-Host "[3/4] Starting frontend on 5173 ..."
    Start-ServiceWindow "Campus-Frontend" (Join-Path $root "frontend-vue") "start-frontend.bat"
    if (-not (Wait-Port 5173 90)) {
        Write-Host "[WARN] Frontend not ready after 90s, check the Campus-Frontend window."
    }
}

Write-Host "[4/4] Starting PyQt admin client ..."
Start-ServiceWindow "Campus-Admin" (Join-Path $root "pyqt-admin-client") "start.bat"

Write-Host ""
Write-Host "All services launched."
Write-Host "Web:    http://localhost:5173"
Write-Host "Health: http://localhost:8080/api/health  (AI: http://localhost:8000/health)"
Write-Host "Login:  admin / 123456  (only exists when demo data is enabled)"
Write-Host ""
