<#
.SYNOPSIS
    Starts a private PostgreSQL cluster for local Pelagic development.

.DESCRIPTION
    Uses the PostgreSQL binaries already installed on this machine, but a
    dedicated data directory under LOCALAPPDATA. It never touches the native
    PostgreSQL service on :5432. The cluster listens on 127.0.0.1:5433 only, with
    trust authentication, and is explicitly a development convenience: do not
    expose it, and do not use it for production.

    The first run initializes the cluster. Later runs start it and make sure the
    database exists.

.EXAMPLE
    .\tools\start-postgres.ps1
    .\tools\start-backend.ps1 -Postgres
#>
[CmdletBinding()]
param(
    [int]$Port = 5433,
    [string]$DataDir = (Join-Path $env:LOCALAPPDATA 'Pelagic\pgdata'),
    [string]$Database = 'pelagic',
    [string]$User = 'pelagic'
)

$ErrorActionPreference = 'Stop'

function Find-PgTool([string]$name) {
    $command = Get-Command $name -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    $candidates = Get-ChildItem (Join-Path $env:ProgramFiles "PostgreSQL\*\bin\$name") -ErrorAction SilentlyContinue
    if ($candidates) {
        return ($candidates | Sort-Object FullName -Descending | Select-Object -First 1).FullName
    }
    throw "Could not find $name. Install PostgreSQL, or put its bin directory on PATH."
}

$pgCtl    = Find-PgTool 'pg_ctl.exe'
$initdb   = Find-PgTool 'initdb.exe'
$psql     = Find-PgTool 'psql.exe'
$createdb = Find-PgTool 'createdb.exe'
$log      = Join-Path (Split-Path -Parent $DataDir) 'postgres.log'

if (-not (Test-Path (Join-Path $DataDir 'PG_VERSION'))) {
    Write-Host "Initializing a development cluster in $DataDir"
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $DataDir) | Out-Null
    & $initdb -D $DataDir -U $User --auth=trust --encoding=UTF8 --no-locale
    if ($LASTEXITCODE -ne 0) { throw 'initdb failed.' }
}

& $pgCtl -D $DataDir status *> $null
if ($LASTEXITCODE -eq 0) {
    Write-Host 'PostgreSQL is already running.' -ForegroundColor Green
} else {
    Write-Host "Starting PostgreSQL on 127.0.0.1:$Port"
    & $pgCtl -D $DataDir -o "-p $Port -h 127.0.0.1" -l $log start
    if ($LASTEXITCODE -ne 0) {
        throw "PostgreSQL did not start. Look at $log"
    }
}

# pg_ctl returns before the server is necessarily accepting connections.
foreach ($attempt in 1..30) {
    & $psql -h 127.0.0.1 -p $Port -U $User -d postgres -tAc 'select 1' *> $null
    if ($LASTEXITCODE -eq 0) { break }
    if ($attempt -eq 30) { throw "PostgreSQL did not answer on port $Port. Look at $log" }
    Start-Sleep -Seconds 1
}

$exists = @(& $psql -h 127.0.0.1 -p $Port -U $User -d postgres -tAc `
    "select 1 from pg_database where datname = '$Database'") -join ''
$exists = $exists.Trim()
if ($exists -ne '1') {
    Write-Host "Creating database $Database"
    & $createdb -h 127.0.0.1 -p $Port -U $User $Database
    if ($LASTEXITCODE -ne 0) { throw "Could not create database $Database." }
}

Write-Host ''
Write-Host "PostgreSQL is ready: jdbc:postgresql://127.0.0.1:$Port/$Database" -ForegroundColor Green
Write-Host 'Start the API against it with: .\tools\start-backend.ps1 -Postgres'
