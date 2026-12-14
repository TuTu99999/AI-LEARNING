param([Parameter(Mandatory=$true)][string]$MigrationFile)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
$migration=(Resolve-Path -LiteralPath $MigrationFile).Path
if ([System.IO.Path]::GetExtension($migration) -ne '.sql') { throw 'Select a SQL migration file.' }
& (Join-Path $PSScriptRoot 'backup.ps1') -Reason pre-schema-change
$env:DOCKER_CONFIG=Join-Path $projectRoot 'docker\client'
$OutputEncoding=[System.Text.UTF8Encoding]::new($false)
Get-Content -LiteralPath $migration -Raw -Encoding UTF8 | & docker exec -i easyenglish-english-1 mariadb --socket=/run/mysqld/mysqld.sock -u root elearning2
if ($LASTEXITCODE -ne 0) { throw 'Migration failed. The verified pre-change backup was retained.' }
