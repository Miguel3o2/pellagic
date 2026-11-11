<#
.SYNOPSIS
    Backs up a PostgreSQL database, restores it into a scratch database, and
    compares every public table's row count.

.DESCRIPTION
    A backup is only a backup once a restore has been tested. This drill dumps
    the source database with pg_dump, restores the custom-format dump into a
    separate database, compares the row count of every base table in the public
    schema, and then drops the scratch database.

    It never writes to the source database. The scratch database is created and
    dropped by this script. The dump file is kept so it can be inspected or
    copied to off-host storage.

    This is a local-development convenience. For a managed production database,
    use the host's snapshot/PITR feature and restore into a separate instance;
    see BACKUP-RESTORE.md.

.PARAMETER HostName
    Database host. The script refuses a non-local host unless -Force is passed.

.PARAMETER Port
    Database port. Defaults to the private development cluster on 5433.

.PARAMETER Database
    Source database. Defaults to pelagic.

.PARAMETER User
    PostgreSQL user. The local development user is a superuser, so it can create
    and drop the scratch database. A production drill needs an admin role with
    CREATEDB; do not use the application's runtime role for that.

.PARAMETER BackupDir
    Where the dump is written. Defaults to %TEMP%\pelagic-backup-drill.

.PARAMETER ScratchDatabase
    Throwaway database name. It must differ from Database and is dropped at the
    end unless -KeepScratch is passed.

.EXAMPLE
    .\tools\backup-restore.ps1

.EXAMPLE
    .\tools\backup-restore.ps1 -BackupDir .\backups -KeepScratch

.EXAMPLE
    $env:PGPASSWORD = '<admin password>'
    .\tools\backup-restore.ps1 -HostName db.internal -Port 5432 -User pelagic_admin -Force
#>
[CmdletBinding()]
param(
    [string]$HostName = '127.0.0.1',
    [int]$Port = 5433,
    [string]$Database = 'pelagic',
    [string]$User = 'pelagic',
    [string]$BackupDir = (Join-Path $env:TEMP 'pelagic-backup-drill'),
    [string]$ScratchDatabase = 'pelagic_restore_drill',
    [switch]$KeepScratch,
    [switch]$Force
)

# Native commands (psql, pg_dump, pg_restore) write NOTICEs to stderr. With
# 'Stop', Windows PowerShell turns a harmless NOTICE into a terminating error.
# Keep cmdlet errors visible, and decide on a native failure from LASTEXITCODE.
$ErrorActionPreference = 'Continue'

function Find-PgTool([string]$name) {
    $command = Get-Command $name -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    $candidates = Get-ChildItem (Join-Path $env:ProgramFiles "PostgreSQL\*\bin\$name") -ErrorAction SilentlyContinue
    if ($candidates) {
        return ($candidates | Sort-Object FullName -Descending | Select-Object -First 1).FullName
    }
    throw "Could not find $name. Install PostgreSQL, or put its bin directory on PATH."
}

$localHosts = @('127.0.0.1', 'localhost', '::1')
if (-not $Force -and $localHosts -notcontains $HostName) {
    throw "Refusing to dump or restore non-local host '$HostName' without -Force. This drill creates and drops a scratch database; it is for a deliberate restore test, not an accidental production change."
}
if ($ScratchDatabase -notmatch '^[A-Za-z0-9_]+$') {
    throw 'ScratchDatabase must contain only letters, digits, and underscores.'
}
if ($ScratchDatabase -eq $Database) {
    throw 'ScratchDatabase must be different from Database.'
}

$pgDump = Find-PgTool 'pg_dump.exe'
$pgRestore = Find-PgTool 'pg_restore.exe'
$psql = Find-PgTool 'psql.exe'

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$dumpFile = Join-Path $BackupDir "$Database-$stamp.dump"
$adminDatabase = 'postgres'

function Invoke-Psql([string]$database, [string]$sql) {
    $output = & $psql -h $HostName -p $Port -U $User -d $database -v ON_ERROR_STOP=1 -t -A -F '|' -c $sql
    if ($LASTEXITCODE -ne 0) {
        throw "psql failed on $database."
    }
    return @($output)
}

function Remove-ScratchDatabase {
    & $psql -h $HostName -p $Port -U $User -d $adminDatabase -v ON_ERROR_STOP=1 `
        -c "DROP DATABASE IF EXISTS `"$ScratchDatabase`";" 2>$null | Out-Null
}

$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()
$createdScratch = $false
$dumpComplete = $false
try {
    Write-Host "Backing up $Database from $HostName`:$Port ..."
    & $pgDump -h $HostName -p $Port -U $User -Fc -f $dumpFile $Database
    if ($LASTEXITCODE -ne 0) { throw 'pg_dump failed.' }
    $dumpComplete = $true
    $size = (Get-Item $dumpFile).Length
    Write-Host ("Backup written: {0} ({1:N1} KB)" -f $dumpFile, ($size / 1KB))

    Write-Host "Creating scratch database $ScratchDatabase ..."
    Remove-ScratchDatabase
    & $psql -h $HostName -p $Port -U $User -d $adminDatabase -v ON_ERROR_STOP=1 `
        -c "CREATE DATABASE `"$ScratchDatabase`";" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the scratch database.' }
    $createdScratch = $true

    Write-Host "Restoring into $ScratchDatabase ..."
    & $pgRestore -h $HostName -p $Port -U $User -d $ScratchDatabase `
        --clean --if-exists --no-owner --no-privileges --exit-on-error $dumpFile
    if ($LASTEXITCODE -ne 0) { throw 'pg_restore failed.' }

    # Count every base table in the public schema. The query is generated from
    # information_schema so a migration that adds a table is covered without
    # editing this script.
    $countSql = @"
SELECT table_name,
       (xpath('/row/c/text()', query_to_xml(format('SELECT count(*) AS c FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text::bigint
FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
ORDER BY table_name;
"@
    $sourceCounts = Invoke-Psql $Database $countSql
    $restoredCounts = Invoke-Psql $ScratchDatabase $countSql

    if (($sourceCounts -join "`n") -ne ($restoredCounts -join "`n")) {
        Write-Host 'Row counts differ:' -ForegroundColor Red
        Compare-Object $sourceCounts $restoredCounts | Format-Table -AutoSize | Out-String | Write-Host
        throw 'Restored row counts do not match the source.'
    }

    $stopwatch.Stop()
    Write-Host ("Restore drill passed: {0} tables and every row count match in {1:N1}s." -f $sourceCounts.Count, $stopwatch.Elapsed.TotalSeconds) -ForegroundColor Green
    Write-Host "Backup retained at $dumpFile"
}
finally {
    if (-not $dumpComplete -and (Test-Path $dumpFile)) {
        Remove-Item $dumpFile -Force -ErrorAction SilentlyContinue
    }
    if ($createdScratch -and -not $KeepScratch) {
        Write-Host "Dropping scratch database $ScratchDatabase ..."
        Remove-ScratchDatabase
    } elseif ($createdScratch) {
        Write-Host "Keeping scratch database $ScratchDatabase (-KeepScratch)."
    }
}
