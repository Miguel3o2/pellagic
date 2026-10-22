<#
.SYNOPSIS
    Stops the Pelagic backend if it is listening on 8080.
#>
[CmdletBinding()]
param(
    [switch]$Postgres
)

$ErrorActionPreference = 'Stop'

$listeners = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if (-not $listeners) {
    Write-Host 'Nothing is listening on 8080.'
    if ($Postgres) { & (Join-Path $PSScriptRoot 'stop-postgres.ps1') }
    exit 0
}

$stopped = 0
foreach ($listener in $listeners) {
    $process = Get-Process -Id $listener.OwningProcess -ErrorAction SilentlyContinue
    if (-not $process) { continue }

    Write-Host ('Stopping ' + $process.ProcessName + ' (pid ' + $process.Id + ')')
    Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
    $stopped = $stopped + 1
}

Start-Sleep -Seconds 2

if ($stopped -gt 0) {
    Write-Host 'Backend stopped.' -ForegroundColor Green
} else {
    Write-Host 'Nothing to stop.' -ForegroundColor Yellow
}

if ($Postgres) {
    & (Join-Path $PSScriptRoot 'stop-postgres.ps1')
}
