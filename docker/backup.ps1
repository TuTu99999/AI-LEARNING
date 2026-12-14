param([string]$Reason='manual', [string]$Verify='')
$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
$python=Join-Path $projectRoot 'ai-service\.venv\Scripts\python.exe'
$arguments=@((Join-Path $PSScriptRoot 'backup.py'))
if ($Verify) { $arguments+=@('--verify',$Verify) } else { $arguments+=@('--reason',$Reason) }
& $python @arguments
if ($LASTEXITCODE -ne 0) { throw 'Backup failed; older verified backups were retained.' }
