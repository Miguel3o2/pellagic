[CmdletBinding()]
param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Passthrough
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$python = Join-Path $root ".venv-ml\Scripts\python.exe"
if (-not (Test-Path $python)) {
    throw "The ML environment is missing. Run `npm run ml:setup` first."
}
$extra = @()
if ($null -ne $Passthrough) {
    $extra = @($Passthrough)
}
& $python (Join-Path $PSScriptRoot "train.py") --smoke --device cuda @extra
exit $LASTEXITCODE
