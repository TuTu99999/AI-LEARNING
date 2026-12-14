import os
import socket
import time

for port in (3306, 6379):
    for attempt in range(60):
        try:
            with socket.create_connection(('127.0.0.1', port), timeout=1):
                break
        except OSError:
            time.sleep(1)
    else:
        raise RuntimeError(f'Local dependency port {port} did not become ready')
os.execvp('java', ['java', '-jar', '/opt/english/backend/backend.jar'])
