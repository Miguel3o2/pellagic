<#
.SYNOPSIS
    Starts the Pelagic backend, loading mail settings from java-backend\.env.

.DESCRIPTION
    Local development convenience.

    If java-backend\.env exists its KEY=VALUE lines are handed to the backend as
    environment variables, which is what switches verification codes from the
    console to real email. If it does not exist the backend still starts, and
    codes print to the console.

    An instance already on 8080 is stopped first, but only if it is a java
    process — the embedded database is single-writer, so two backends cannot
    share it anyway.

    In production these settings belong in the host's environment, not in a file
    on disk.

.EXAMPLE
    .\tools\start-backend.ps1

.EXAMPLE
    .\tools\start-backend.ps1 -Rebuild

.EXAMPLE
    .\tools\start-backend.ps1 -Postgres
    Starts the private local PostgreSQL cluster on :5433 if needed, then points
    the API at it. The H2 file is left untouched as a fallback/backup.
#>
[CmdletBinding()]
param(
    [switch]$Rebuild,
    [switch]$Postgres,
    [int]$PgPort = 5433,
    [string]$PgDatabase = 'pelagic',
    [string]$PgUser = 'pelagic',
    [string]$PgPassword = ''
)

$ErrorActionPreference = 'Stop'

$repoRoot   = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot 'java-backend'
$jarPath    = Join-Path $backendDir 'target\job-agentic-backend-1.0.0.jar'
$envPath    = Join-Path $backendDir '.env'
$outLog     = Join-Path $env:TEMP 'pelagic-backend.log'
$errLog     = Join-Path $env:TEMP 'pelagic-backend.err.log'

if (-not (Test-Path $jarPath) -and -not $Rebuild) {
    throw "No jar at $jarPath. Build it first: .\tools\start-backend.ps1 -Rebuild"
}

$existing = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($existing) {
    $owners = $existing |
        ForEach-Object { Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue } |
        Where-Object { $_ } |
        Select-Object -Unique

    $javaOwners = $owners | Where-Object { $_.ProcessName -eq 'java' }
    if (-not $javaOwners) {
        $names = ($owners | ForEach-Object { $_.ProcessName }) -join ', '
        throw "Port 8080 is held by something that is not the backend ($names). Stop it yourself first."
    }

    Write-Host 'Stopping the backend already running on 8080...'
    foreach ($owner in $javaOwners) {
        Stop-Process -Id $owner.Id -Force -ErrorAction SilentlyContinue
    }
    Start-Sleep -Seconds 3
}

# The build happens after the running copy is stopped, and not before: a running
# backend holds target\job-agentic-backend-1.0.0.jar open, so `mvnw clean` cannot
# delete it and the build fails with "the file is being used by another process".
# Stopping first is also the only order that leaves a half-built tree if Maven
# fails, rather than a stopped service and an unbuildable one.
if ($Rebuild) {
    Write-Host 'Building the jar (this takes a minute)...'
    Push-Location $backendDir
    try {
        & .\mvnw.cmd clean package -DskipTests
    } finally {
        Pop-Location
    }
    if ($LASTEXITCODE -ne 0) {
        throw 'The Maven build failed, so the jar was not replaced.'
    }
}

if (Test-Path $envPath) {
    $applied = 0
    foreach ($line in Get-Content $envPath) {
        $text = $line.Trim()
        if ($text.Length -eq 0) { continue }
        if ($text.StartsWith('#')) { continue }

        $pair = $text.Split('=', 2)
        if ($pair.Count -ne 2) { continue }

        $name = $pair[0].Trim()
        if ($name.Length -eq 0) { continue }

        $value = $pair[1].Trim().Trim('"', "'")
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
        $applied = $applied + 1
    }
    Write-Host "Loaded $applied setting(s) from java-backend\.env"
} else {
    Write-Host 'No java-backend\.env yet - copy .env.example to enable email.' -ForegroundColor Yellow
}

if ($Postgres) {
    $pgListener = Get-NetTCPConnection -LocalPort $PgPort -State Listen -ErrorAction SilentlyContinue
    if (-not $pgListener) {
        Write-Host "Starting the private PostgreSQL cluster on :$PgPort..."
        & (Join-Path $PSScriptRoot 'start-postgres.ps1') `
            -Port $PgPort -Database $PgDatabase -User $PgUser
        if ($LASTEXITCODE -ne 0) { throw 'The local PostgreSQL cluster did not start.' }
    }

    # Explicit switch wins over anything a local .env may have set.
    $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://127.0.0.1:$PgPort/$PgDatabase"
    $env:SPRING_DATASOURCE_USERNAME = $PgUser
    $env:SPRING_DATASOURCE_PASSWORD = $PgPassword
}

if ([Environment]::GetEnvironmentVariable('SPRING_MAIL_HOST', 'Process')) {
    Write-Host 'Verification codes will be emailed.' -ForegroundColor Green
} else {
    Write-Host 'SPRING_MAIL_HOST is unset, so codes will print to the console.' -ForegroundColor Yellow
}

Write-Host "Starting the backend. Log: $outLog"
# A relative jar path, deliberately: Start-Process joins -ArgumentList into a
# single string without quoting, so an absolute path containing a space — this
# project lives in "job agentic" — gets split at the space and java reports
# "Unable to access jarfile". The working directory makes it unambiguous.
Start-Process -FilePath 'java' `
    -ArgumentList '-jar', 'target\job-agentic-backend-1.0.0.jar' `
    -WorkingDirectory $backendDir `
    -RedirectStandardOutput $outLog `
    -RedirectStandardError $errLog `
    -NoNewWindow

foreach ($attempt in 1..60) {
    Start-Sleep -Seconds 1

    $health = $null
    try {
        $health = Invoke-RestMethod -Uri 'http://localhost:8080/api/health' -TimeoutSec 2
    } catch {
        $health = $null
    }

    if ($health -and $health.status -eq 'ok') {
        $config = Invoke-RestMethod -Uri 'http://localhost:8080/api/config' -TimeoutSec 5
        Write-Host ''
        Write-Host 'Backend is up on http://localhost:8080' -ForegroundColor Green
        Write-Host ('  code delivery  : ' + $config.codeDelivery)
        Write-Host ('  sign-up allows : ' + ($config.signupDomains -join ', '))
        $dbLabel = if ($Postgres) {
            "PostgreSQL on :$PgPort/$PgDatabase"
        } else {
            'configured datasource (H2 unless SPRING_DATASOURCE_URL is set)'
        }
        Write-Host ('  database       : ' + $dbLabel)
        exit 0
    }
}

Write-Host 'The backend did not answer on 8080 within 60 seconds.' -ForegroundColor Red
Write-Host "Look at $outLog and $errLog" -ForegroundColor Red
exit 1
