BACKUP AND RESTORE

Daily schedule: EasyEnglish-DailyBackup, 21:00 Asia/Ho_Chi_Minh (Windows local time).
The Windows user must be logged in and Docker Engine must be running. Missed triggers
run when Windows can run the task. A Docker failure produces a failed task, not a fake
successful backup; older snapshots are retained.

Run manually from the project root:
  .\docker\backup.ps1 -Reason manual
Verify a selected snapshot without touching the live DB:
  .\docker\backup.ps1 -Verify 'E:\Android nâng cao\backups\pre-update\SNAPSHOT'
Before a schema migration:
  .\docker\apply-db-change.ps1 -MigrationFile '.\path\migration.sql'
The wrapper backs up before executing the SQL and stops if backup fails.
Updating through .\run-docker.ps1 -Build also backs up first.
Direct docker commands or arbitrary manual SQL cannot be intercepted by this wrapper.

Retention: one successful daily snapshot per date, latest 7 daily; one weekly snapshot
per ISO week (Sunday), latest 4 weekly; latest 7 additional pre-update/manual snapshots.
Pruning only runs after the new archive validates. Partial snapshots never replace a
good backup. Container is briefly stopped for consistent MariaDB/Redis/AI/router data,
then restarted automatically. Expect a short service interruption at backup time.

Contents: the complete english-data volume plus runtime.env/compose configuration.
This includes accounts, history, AI SQLite jobs, saved vocabulary, router/provider
settings and secrets. The NTFS backup folder is private to the current user and SYSTEM.
These archives are not additionally encrypted and must not be uploaded/shared publicly.
Keep a separate protected off-machine copy for disk-failure protection.

Restore verification creates a separate temporary volume, checks SHA-256, extracts the
archive, boots only the restored MariaDB with networking disabled and checks user,
question and answer tables. It removes only its own test container/volume afterwards.
It does not switch production to a restored DB. For real recovery, preserve the current
volume, restore into a NEW volume, validate, then deliberately switch compose to that
volume. Keep matching runtime configuration and the recorded image ID.
