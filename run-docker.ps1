param([switch]$Build)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
# Public base images do not require the machine's Docker credential helper.
$env:DOCKER_CONFIG = Join-Path $PSScriptRoot 'docker\client'
& docker info --format '{{.ServerVersion}}' 2>$null
if ($LASTEXITCODE -ne 0) { throw 'Open Docker Desktop and wait for the engine to be ready, then retry.' }

if ($Build) {
    & docker container inspect easyenglish-english-1 *> $null
    if ($LASTEXITCODE -eq 0) {
        & (Join-Path $PSScriptRoot 'docker\backup.ps1') -Reason pre-update
    }
}

$candidates = @(
    (Join-Path $PSScriptRoot 'ai-service\.venv\Scripts\python.exe'),
    'D:\DevTools\Python312\python.exe'
)
$python = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (!$python) {
    $python = (Get-Command python -ErrorAction SilentlyContinue).Source
}
if (!$python) { throw 'Python 3 is required once to prepare private runtime settings.' }
& $python docker/prepare.py
if ($LASTEXITCODE -ne 0) { throw 'Could not prepare runtime settings.' }

# Use the existing image on later runs; rebuild only on request or first use.
& docker image inspect easyenglish-all-in-one:local *> $null
$needsBuild = $LASTEXITCODE -ne 0 -or $Build
$arguments = @('compose', 'up', '-d', '--wait', '--wait-timeout', '240')
if ($needsBuild) { $arguments += '--build' }
& docker @arguments
if ($LASTEXITCODE -ne 0) { throw 'Container startup failed. Run: docker compose logs --tail 100' }
$webPort = if ($env:WEB_PORT) { $env:WEB_PORT } else { '8088' }
Write-Host "Web: http://localhost:$webPort"
Write-Host 'Backend for Android: http://10.0.2.2:8081/api/'
Write-Host '9Router: http://localhost:20129'
Write-Host 'Stop: docker compose down (keeps saved data).'
