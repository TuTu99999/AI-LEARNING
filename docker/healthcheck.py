import socket
import subprocess
import urllib.request

subprocess.run(['mariadb', '--socket=/run/mysqld/mysqld.sock', '-u', 'root', '-N', '-e', 'SELECT 1'], check=True, stdout=subprocess.DEVNULL)
for url in ('http://127.0.0.1:8080/', 'http://127.0.0.1:8081/api/v3/api-docs', 'http://127.0.0.1:5000/api/health', 'http://127.0.0.1:20128/'):
    with urllib.request.urlopen(url, timeout=3) as response:
        assert response.status == 200
with socket.create_connection(('127.0.0.1', 6379), timeout=2) as connection:
    connection.sendall(b'*1\r\n$4\r\nPING\r\n')
    assert connection.recv(32).startswith(b'+PONG')
