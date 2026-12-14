#!/bin/sh
set -eu
mkdir -p /data/mysql /data/redis /data/ai /data/router/db /data/secrets /run/mysqld
chown -R mysql:mysql /data/mysql /run/mysqld
if [ ! -d /data/mysql/mysql ]; then
    mariadb-install-db --user=mysql --datadir=/data/mysql --auth-root-authentication-method=socket --skip-test-db >/dev/null
fi
mariadbd --user=mysql --datadir=/data/mysql --socket=/run/mysqld/mysqld.sock --pid-file=/run/mysqld/bootstrap.pid --bind-address=127.0.0.1 --skip-log-bin &
database_pid=$!
trap 'kill -TERM "$database_pid" 2>/dev/null || true' INT TERM EXIT
attempt=0
until mariadb --socket=/run/mysqld/mysqld.sock -u root -N -e 'SELECT 1' >/dev/null 2>&1; do
    attempt=$((attempt + 1))
    if [ "$attempt" -ge 60 ]; then echo 'Database failed to start' >&2; exit 1; fi
    sleep 1
done
python /opt/english/docker/bootstrap.py
. /run/english-env
mariadb --socket=/run/mysqld/mysqld.sock -u root -e 'SHUTDOWN'
wait "$database_pid"
trap - INT TERM EXIT
exec /opt/venv/bin/supervisord -n -c /etc/supervisor/supervisord.conf
