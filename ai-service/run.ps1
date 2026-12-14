$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$python = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
if (!(Test-Path $python)) {
    throw 'Create .venv with Python 3.12 and install requirements_rag.txt first.'
}
if (!$env:HF_HOME) { $env:HF_HOME = Join-Path $PSScriptRoot 'models\huggingface' }
$env:PYTHONUNBUFFERED = '1'
& $python api_service_rag.py
exit $LASTEXITCODE
