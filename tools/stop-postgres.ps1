<#
.SYNOPSIS
    Stops the private local PostgreSQL cluster started by start-postgres.ps1.

.DESCRIPTION
    Only the cluster under LOCALAPPDATA\Pelagic\pgdata is touched. The native
    PostgreSQL service on :5432 is left alone.
#>
[CmdletBinding()]
param(
    [string]$DataDir = (Join-Path $env:LOCALAPPDATA 'Pelagic\pgdata')
)

$ErrorActionPreference = 'Stop'

function Find-PgCtl {
    $command = Get-Command 'pg_ctl.exe' -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    $candidates = Get-ChildItem (Join-Path $env:ProgramFiles 'PostgreSQL\*\bin\pg_ctl.exe') -ErrorAction SilentlyContinue
    if ($candidates) {
        return ($candidates | Sort-Object FullName -Descending | Select-Object -First 1).FullName
    }
    throw 'Could not find pg_ctl.exe.'
}

if (-not (Test-Path (Join-Path $DataDir 'PG_VERSION'))) {
    Write-Host 'No local PostgreSQL cluster has been initialized.' -ForegroundColor Yellow
    exit 0
}

$pgCtl = Find-PgCtl
& $pgCtl -D $DataDir status *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Local PostgreSQL is not running.' -ForegroundColor Yellow
    exit 0
}

& $pgCtl -D $DataDir stop -m fast
if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL did not stop cleanly.' }
Write-Host 'Local PostgreSQL stopped.' -ForegroundColor Green
