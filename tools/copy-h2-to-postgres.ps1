<#
.SYNOPSIS
    Copies the development H2 database into an empty PostgreSQL database.

.DESCRIPTION
    One-time migration aid, not a general-purpose ETL tool. It stops nothing:
    H2 is single-writer, so the backend must already be stopped. The target must
    already have the Flyway schema (start the backend against it once, then stop
    it) and must be empty unless -Replace is supplied.

    The H2 file is left untouched, as a backup. PostgreSQL owns the ids after the
    copy; identity sequences are advanced to the largest id in each table.

.EXAMPLE
    .\tools\stop-backend.ps1
    # Start once against Postgres so Flyway creates the schema, then stop it.
    .\tools\copy-h2-to-postgres.ps1

.EXAMPLE
    .\tools\copy-h2-to-postgres.ps1 -Replace
#>
[CmdletBinding()]
param(
    [string]$H2Url,
    [string]$PgUrl = 'jdbc:postgresql://127.0.0.1:5433/pelagic',
    [string]$PgUser = 'pelagic',
    [string]$PgPassword = '',
    [switch]$Replace
)

$ErrorActionPreference = 'Stop'

$repoRoot   = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot 'java-backend'
$source     = Join-Path $PSScriptRoot 'db-migrate\CopyH2ToPostgres.java'
$outDir     = Join-Path $PSScriptRoot 'db-migrate\out'
$classpath  = Join-Path $backendDir 'target\db-copy-classpath.txt'

if (-not $H2Url) {
    $H2Url = 'jdbc:h2:file:' + (Join-Path $backendDir 'data\pelagic')
}

$listener = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($listener) {
    throw 'The backend is listening on 8080. Stop it first; H2 cannot be read while it owns the file.'
}

if (-not (Test-Path $source)) {
    throw "Copy source not found at $source"
}

Write-Host 'Resolving the H2 and PostgreSQL drivers from Maven...'
Push-Location $backendDir
try {
    & .\mvnw.cmd -q dependency:build-classpath "-Dmdep.outputFile=$classpath"
} finally {
    Pop-Location
}
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $classpath)) {
    throw 'Could not resolve the Maven classpath.'
}

$deps = (Get-Content $classpath -Raw).Trim()
if (-not $deps) { throw 'The Maven classpath file is empty.' }

New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Write-Host 'Compiling the copy helper...'
& javac -cp $deps -d $outDir $source
if ($LASTEXITCODE -ne 0) { throw 'javac failed.' }

$argsList = @(
    '-cp', "$outDir;$deps",
    'CopyH2ToPostgres',
    $H2Url,
    $PgUrl,
    $PgUser
)
if ($PgPassword) { $argsList += $PgPassword }
if ($Replace) { $argsList += '--replace' }

Write-Host "Copying $H2Url"
Write-Host "       -> $PgUrl"
& java @argsList
if ($LASTEXITCODE -ne 0) { throw 'The copy failed; PostgreSQL was rolled back.' }

Write-Host ''
Write-Host 'Copy complete. The H2 file has not been deleted.' -ForegroundColor Green
