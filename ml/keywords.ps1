param(
    [string]$InputDir,
    [string]$Output
)

$ErrorActionPreference = 'Stop'

if (-not $InputDir) {
    $InputDir = Join-Path $PSScriptRoot '..\java-backend\data\training\resumes'
}
if (-not $Output) {
    $Output = Join-Path $PSScriptRoot 'models\keyword-effectiveness.json'
}

$python = Join-Path $PSScriptRoot '..\.venv-ml\Scripts\python.exe'
if (-not (Test-Path $python)) {
    throw 'The ML virtual environment is missing. Run `npm run ml:setup` first.'
}

& $python (Join-Path $PSScriptRoot 'keyword_effectiveness.py') `
    --input $InputDir `
    --output $Output
exit $LASTEXITCODE
