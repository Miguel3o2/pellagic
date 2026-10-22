<#
.SYNOPSIS
    Assigns a Pelagic plan to an existing account.

.DESCRIPTION
    Billing is not connected, so a plan is still set by whoever operates the
    product. This is the supported way to do it: it validates the plan and status
    names, updates one account by email in a transaction, and prints the row back.
    It is deliberately not an HTTP endpoint - there is no admin role in the
    product, and adding one just to avoid a shell command would widen the
    authentication surface for a task that runs a few times a month.

    It talks to PostgreSQL with psql. The private development cluster from
    start-postgres.ps1 is the default. The account must already exist; this
    command refuses to create one, because a subscription without a verified
    mailbox is not a customer.

.EXAMPLE
    .\tools\set-plan.ps1 -Email someone@gmail.com -Plan STARTER

.EXAMPLE
    .\tools\set-plan.ps1 -Email someone@gmail.com -Plan PRO -Automation true

.EXAMPLE
    .\tools\set-plan.ps1 -Email someone@gmail.com -Plan FREE -Status PAUSED
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Email,

    [Parameter(Mandatory = $true)]
    [ValidateSet('FREE', 'STARTER', 'PRO')]
    [string]$Plan,

    [ValidateSet('ACTIVE', 'PAUSED', 'CANCELED')]
    [string]$Status = 'ACTIVE',

    # Leave unset to preserve the current standing instruction on an existing
    # row. A new row starts with automation off, which is the safe default.
    [ValidateSet('', 'true', 'false')]
    [string]$Automation = '',

    [int]$Port = 5433,
    [string]$Database = 'pelagic',
    [string]$User = 'pelagic',
    [string]$Password = ''
)

$ErrorActionPreference = 'Stop'

function Find-Psql {
    $command = Get-Command 'psql.exe' -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    $candidates = Get-ChildItem (Join-Path $env:ProgramFiles 'PostgreSQL\*\bin\psql.exe') -ErrorAction SilentlyContinue
    if ($candidates) {
        return ($candidates | Sort-Object FullName -Descending | Select-Object -First 1).FullName
    }
    throw 'Could not find psql.exe. Install PostgreSQL, or put its bin directory on PATH.'
}

if ($Plan -eq 'FREE' -and $Automation -eq 'true') {
    throw 'FREE has no application allowance, so automation cannot be enabled on it.'
}

if (-not (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)) {
    throw "Nothing is listening on PostgreSQL port $Port. Start the database first."
}

$psql = Find-Psql
if ($Password) { $env:PGPASSWORD = $Password }

$sql = @'
begin;
insert into subscriptions (user_id, plan, status, automation_enabled, created_at, updated_at)
select id, :'plan', :'status',
       coalesce(nullif(:'automation', '')::boolean, false),
       current_timestamp, current_timestamp
  from users
 where email = :'email'
on conflict (user_id) do update
   set plan = excluded.plan,
       status = excluded.status,
       automation_enabled =
           coalesce(nullif(:'automation', '')::boolean, subscriptions.automation_enabled),
       updated_at = excluded.updated_at;

select u.email, s.plan, s.status, s.automation_enabled, s.updated_at
  from subscriptions s
  join users u on u.id = s.user_id
 where u.email = :'email';
commit;
'@

# psql does not interpolate -v variables in a -c command. A temp file is the
# smallest way to keep the email out of the SQL string without writing an
# escaping function that only looks safe.
$tmp = Join-Path ([IO.Path]::GetTempPath()) "pelagic-set-plan-$([guid]::NewGuid()).sql"
[IO.File]::WriteAllText($tmp, $sql, [Text.UTF8Encoding]::new($false))
try {
    $output = @(& $psql -h 127.0.0.1 -p $Port -U $User -d $Database -v ON_ERROR_STOP=1 `
        -v "email=$Email" -v "plan=$Plan" -v "status=$Status" -v "automation=$Automation" `
        -f $tmp)
    if ($LASTEXITCODE -ne 0) {
        throw 'The plan update failed; the transaction was rolled back.'
    }
} finally {
    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
}

if ($output -match 'INSERT 0 0') {
    throw "No account exists for $Email. Create and verify the account first."
}

$output
