"""Consistent cold-volume backups. Never restores over the live database."""
import argparse,datetime,hashlib,json,os,shutil,subprocess,sys,tarfile,uuid
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
BACKUPS=ROOT/'backups'
ENV=dict(os.environ,DOCKER_CONFIG=str(ROOT/'docker/client'))
CONTAINER='easyenglish-english-1'
VOLUME='easyenglish_english-data'
IMAGE='easyenglish-all-in-one:local'

def docker(*args,timeout=180):
 r=subprocess.run(['docker',*args],env=ENV,cwd=ROOT,capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=timeout)
 if r.returncode: raise RuntimeError('Docker command failed: '+str(args[:2])+'; '+r.stderr[:200])
 return r.stdout.strip()

def sha(path):
 h=hashlib.sha256()
 with path.open('rb') as f:
  for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
 return h.hexdigest()

def prune_completed(folder,keep):
 if not folder.exists():return
 completed=sorted([p for p in folder.iterdir() if p.is_dir() and not p.is_symlink() and (p/'manifest.json').exists()],reverse=True)
 for old in completed[keep:]:
  resolved=old.resolve()
  if resolved.parent!=folder.resolve() or not resolved.is_relative_to(BACKUPS.resolve()):raise ValueError('Unsafe backup retention path')
  shutil.rmtree(resolved)

def backup(reason):
 BACKUPS.mkdir(exist_ok=True)
 # NTFS ACL restricts this folder, including runtime credentials, to the operator and SYSTEM.
 if os.name=='nt':
  identity=subprocess.check_output(['whoami'],text=True).strip()
  subprocess.run(['icacls',str(BACKUPS),'/inheritance:r','/grant:r',identity+':(OI)(CI)F','SYSTEM:(OI)(CI)F'],check=True,capture_output=True)
 lock=(BACKUPS/'.backup.lock').open('a+b')
 if os.name=='nt':
  import msvcrt
  lock.seek(0);lock.write(b'0');lock.flush();lock.seek(0)
  msvcrt.locking(lock.fileno(),msvcrt.LK_NBLCK,1)
 now=datetime.datetime.now();name=now.strftime('%Y%m%d-%H%M%S')+'-'+uuid.uuid4().hex[:6]
 if reason=='daily':
  existing=BACKUPS/'daily'/now.strftime('%Y%m%d')
  if (existing/'manifest.json').exists():
   saved=json.loads((existing/'manifest.json').read_text(encoding='utf-8'))
   if sha(existing/'volume.tar.gz')==saved['sha256']:
    print(json.dumps({'status':'PASS','backup':str(existing),'already_backed_up_today':True}));lock.close();return existing
 stage=BACKUPS/('.pending-'+name);stage.mkdir()
 running=docker('inspect','--format','{{.State.Running}}',CONTAINER)=='true'
 image=docker('inspect','--format','{{.Image}}',CONTAINER)
 try:
  if running:docker('stop','--time','45',CONTAINER,timeout=90)
  # Read-only source; tar preserves Linux ownership/modes needed by MariaDB.
  code="import tarfile; t=tarfile.open('/backup/volume.tar.gz','w:gz',compresslevel=1); t.add('/source',arcname='data',recursive=True); t.close()"
  docker('run','--rm','--network','none','--entrypoint','python','-v',VOLUME+':/source:ro','-v',str(stage)+':/backup',image,'-c',code,timeout=600)
 finally:
  if running:docker('start',CONTAINER,timeout=90)
 try:
  config=stage/'runtime';config.mkdir()
  for rel in ('compose.yaml','docker/local/runtime.env'):
   source=ROOT/rel
   if source.exists():shutil.copy2(source,config/source.name)
  archive=stage/'volume.tar.gz'
  with tarfile.open(archive) as t:
   names=t.getnames()
   if 'data/mysql' not in names or 'data/ai' not in names:raise RuntimeError('Required data directories missing')
   for member in t:
    if member.isfile():
     with t.extractfile(member) as f:
      while f.read(1024*1024):pass
  manifest={'created_at':now.isoformat(),'reason':reason,'volume':VOLUME,'container_image_id':image,'sha256':sha(archive),'bytes':archive.stat().st_size,'consistent_cold_snapshot':True,'contains_private_credentials':True}
  (stage/'manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
  kind='daily' if reason=='daily' else 'pre-update'
  destination=BACKUPS/kind/(now.strftime('%Y%m%d') if reason=='daily' else name)
  destination.parent.mkdir(exist_ok=True);stage.rename(destination)
  if now.weekday()==6:
   year,week,_=now.isocalendar()
   weekly=BACKUPS/'weekly'/f'{year}-W{week:02d}'
   weekly.parent.mkdir(exist_ok=True)
   if not weekly.exists():shutil.copytree(destination,weekly)
  # Prune only completed directories belonging to this backup program, after validation succeeds.
  for kind,keep in [('daily',7),('weekly',4),('pre-update',7)]:
   prune_completed(BACKUPS/kind,keep)
  print(json.dumps({'status':'PASS','backup':str(destination),'bytes':manifest['bytes'],'sha256':manifest['sha256']}))
  return destination
 finally:lock.close()

def restore_check(source):
 source=source.resolve()
 if not source.is_relative_to(BACKUPS.resolve()):raise ValueError('Select a backup inside the project backup directory')
 manifest=json.loads((source/'manifest.json').read_text(encoding='utf-8'))
 if sha(source/'volume.tar.gz')!=manifest['sha256']:raise ValueError('Backup checksum mismatch')
 volume='easyenglish-backup-verify-'+uuid.uuid4().hex[:12]
 docker('volume','create',volume)
 try:
  code="import tarfile; t=tarfile.open('/backup/volume.tar.gz'); t.extractall('/restore',filter='data'); print('Restored archive into isolated volume')"
  docker('run','--rm','--network','none','--entrypoint','python','-v',volume+':/restore','-v',str(source)+':/backup:ro',IMAGE,'-c',code,timeout=600)
  sqlite_code="""import pathlib,sqlite3,json
count=0
for p in pathlib.Path('/restore/data').rglob('*'):
 if p.is_file() and p.suffix in ('.db','.sqlite','.sqlite3'):
  with p.open('rb') as f: header=f.read(16)
  if header==b'SQLite format 3\\x00':
   c=sqlite3.connect('file:'+str(p)+'?mode=ro',uri=True)
   assert c.execute('PRAGMA integrity_check').fetchone()[0]=='ok','SQLite integrity check failed'
   c.close();count+=1
print(json.dumps({'sqlite_databases_checked':count}))
"""
  sqlite_result=json.loads(docker('run','--rm','--network','none','--entrypoint','python','-v',volume+':/restore',IMAGE,'-c',sqlite_code))
  # Boot only the copied MariaDB, with networking disabled. Query actual restored user tables.
  name=volume+'-db'
  command="chown -R mysql:mysql /restore/data/mysql; mkdir -p /run/mysqld; chown mysql:mysql /run/mysqld; exec mariadbd --user=mysql --datadir=/restore/data/mysql --socket=/run/mysqld/verify.sock --skip-networking --skip-log-bin"
  docker('run','-d','--name',name,'--network','none','--entrypoint','sh','-v',volume+':/restore',IMAGE,'-c',command)
  import time
  for attempt in range(45):
   try:
    tables=docker('exec',name,'mariadb','--socket=/run/mysqld/verify.sock','-u','root','-N','-e',"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='elearning2'")
    if int(tables)>0:break
   except RuntimeError:pass
   time.sleep(1)
  else:raise RuntimeError('Restored MariaDB failed verification')
  docker('exec',name,'mariadb','--socket=/run/mysqld/verify.sock','-u','root','-e','CHECK TABLE elearning2.users,elearning2.questions,elearning2.user_answers')
  print(json.dumps({'status':'PASS','restored_table_count':int(tables),**sqlite_result,'live_database_untouched':True}))
 finally:
  try:docker('rm','-f',volume+'-db')
  except RuntimeError:pass
  assert volume.startswith('easyenglish-backup-verify-')
  docker('volume','rm',volume)

if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('--reason',default='daily');parser.add_argument('--verify',type=Path)
 args=parser.parse_args()
 if args.verify:restore_check(args.verify)
 else:backup(args.reason)
