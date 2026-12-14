"""Initialize container-owned data once; never import personal accounts into the image."""
import json
import os
import secrets
import shlex
import shutil
import subprocess
from pathlib import Path

DATA = Path('/data')


def sql(value):
    return "'" + value.replace('\\', '\\\\').replace("'", "''") + "'"


def execute(statement):
    subprocess.run(['mariadb', '--socket=/run/mysqld/mysqld.sock', '-u', 'root'], input=statement, text=True, check=True)


def initialize(data=DATA, bundle=Path('/opt/english/docker'), env_file=Path('/run/english-env'), router_seed=Path('/seed/router/data.sqlite')):
    secrets_file = data / 'secrets/settings.json'
    saved = json.loads(secrets_file.read_text()) if secrets_file.exists() else {}
    for name in ('DB_PASSWORD', 'JWT_KEY'):
        saved[name] = os.getenv(name) or saved.get(name) or secrets.token_urlsafe(64)
    secrets_file.write_text(json.dumps(saved))
    secrets_file.chmod(0o600)
    env_file.write_text(''.join(f'export {name}={shlex.quote(value)}\n' for name, value in saved.items()))
    env_file.chmod(0o600)
    execute("CREATE DATABASE IF NOT EXISTS elearning2 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;\n"
            "CREATE USER IF NOT EXISTS 'easyenglish'@'127.0.0.1' IDENTIFIED BY " + sql(saved['DB_PASSWORD']) + ";\n"
            "ALTER USER 'easyenglish'@'127.0.0.1' IDENTIFIED BY " + sql(saved['DB_PASSWORD']) + ";\n"
            "GRANT ALL ON elearning2.* TO 'easyenglish'@'127.0.0.1';\n")
    marker = data / 'mysql/.english-seeded'
    if not marker.exists():
        for filename in ('schema.sql', 'demo-data.sql'):
            execute('USE elearning2;\n' + (bundle / filename).read_text(encoding='utf-8'))
        marker.touch()
        print('Imported the five demo exams. Personal accounts and history were not bundled.', flush=True)
    router_database = data / 'router/db/data.sqlite'
    if not router_database.exists() and router_seed.exists():
        shutil.copyfile(router_seed, router_database)
        router_database.chmod(0o600)


if __name__ == '__main__':
    initialize()
