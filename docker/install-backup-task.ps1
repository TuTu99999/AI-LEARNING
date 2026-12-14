$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot -Parent
$script=Join-Path $PSScriptRoot 'backup.ps1'
$action=New-ScheduledTaskAction -Execute 'powershell.exe' -Argument ('-NoProfile -NonInteractive -ExecutionPolicy Bypass -File "'+$script+'" -Reason daily') -WorkingDirectory $projectRoot
$trigger=New-ScheduledTaskTrigger -Daily -At '21:00'
$settings=New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Minutes 30)
$identity=[System.Security.Principal.WindowsIdentity]::GetCurrent().Name
$principal=New-ScheduledTaskPrincipal -UserId $identity -LogonType Interactive -RunLevel Limited
Register-ScheduledTask -TaskName 'EasyEnglish-DailyBackup' -Action $action -Trigger $trigger -Settings $settings -Principal $principal -Description 'Daily 21:00 backup; keep 7 daily and 4 Sunday weekly snapshots. Requires Docker Engine running.' -Force | Select-Object TaskName,State
