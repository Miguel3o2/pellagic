[CmdletBinding()]
param(
    [string]$TorchIndexUrl = "https://download.pytorch.org/whl/cu128"
)

$ErrorActionPreference = "Stop"
$ml = $PSScriptRoot
$root = Split-Path -Parent $ml
$venv = Join-Path $root ".venv-ml"
$python = Join-Path $venv "Scripts\python.exe"

if (-not (Test-Path $python)) {
    Write-Host "Creating Python 3.11 virtual environment at $venv"
    py -3.11 -m venv $venv
}

Write-Host "Installing Python package dependencies"
& $python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed" }
& $python -m pip install -r (Join-Path $ml "requirements.txt")
if ($LASTEXITCODE -ne 0) { throw "Python dependency install failed" }

Write-Host "Installing CUDA PyTorch from $TorchIndexUrl"
& $python -m pip install --upgrade torch --index-url $TorchIndexUrl
if ($LASTEXITCODE -ne 0) { throw "CUDA PyTorch install failed" }

Write-Host "Checking CUDA availability"
& $python -c @"
import torch
print('torch', torch.__version__)
print('cuda available', torch.cuda.is_available())
print('torch cuda', torch.version.cuda)
if torch.cuda.is_available():
    print('gpu', torch.cuda.get_device_name(0))
    props = torch.cuda.get_device_properties(0)
    print('capability', f'{props.major}.{props.minor}')
    print('memory MiB', round(props.total_memory / (1024 ** 2)))
else:
    print('gpu none')
"@
if ($LASTEXITCODE -ne 0) { throw "CUDA availability check failed" }
