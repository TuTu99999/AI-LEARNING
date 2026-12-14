import importlib.util
import tempfile
import unittest
from pathlib import Path

spec=importlib.util.spec_from_file_location('backup',Path(__file__).parents[1]/'backup.py')
backup=importlib.util.module_from_spec(spec);spec.loader.exec_module(backup)

class BackupTests(unittest.TestCase):
 def test_retention_keeps_seven_daily_and_four_weekly_without_removing_incomplete_backups(self):
  original=backup.BACKUPS
  with tempfile.TemporaryDirectory() as temp:
   backup.BACKUPS=Path(temp)
   try:
    for kind,keep in [('daily',7),('weekly',4)]:
     folder=backup.BACKUPS/kind;folder.mkdir()
     for n in range(10):
      item=folder/f'202611{n:02d}';item.mkdir();(item/'manifest.json').write_text('{}')
     pending=folder/'incomplete';pending.mkdir()
     backup.prune_completed(folder,keep)
     assert len(list(folder.glob('*/manifest.json')))==keep
     assert not (folder/'20261100').exists()
     assert (folder/'20261109').exists()
     assert pending.exists()
   finally:backup.BACKUPS=original

 def test_corrupted_backup_cannot_be_restored(self):
  original=backup.BACKUPS
  with tempfile.TemporaryDirectory() as temp:
   backup.BACKUPS=Path(temp)
   try:
    (backup.BACKUPS/'manifest.json').write_text('{"sha256":"wrong"}')
    (backup.BACKUPS/'volume.tar.gz').write_bytes(b'corrupted')
    with self.assertRaisesRegex(ValueError,'checksum'):backup.restore_check(backup.BACKUPS)
   finally:backup.BACKUPS=original
