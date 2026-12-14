"""Create private runtime settings and a consistent 9Router DB snapshot outside the image."""
import os
import re
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LOCAL = ROOT / 'docker/local'
ALLOWED = re.compile(r'^(OPENAI_|GEMINI_|GROQ_|LLM_|CHATBOT_PROVIDER_|BREVO_|JWT_|GOOGLE_|FACEBOOK_|S3_|WRITING_|REVIEWER_|AI_ROLLOUT_|EMAIL_VERIFICATION_)')


def read_env(path):
    result = {}
    if not path.exists():
        return result
    for raw in path.read_text(encoding='utf-8-sig').splitlines():
        line = raw.strip().removeprefix('export ')
        if line.startswith('#') or '=' not in line:
            continue
        name, value = line.split('=', 1)
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        if ALLOWED.match(name.strip()):
            result[name.strip()] = value
    return result


def main():
    LOCAL.mkdir(parents=True, exist_ok=True)
    runtime = LOCAL / 'runtime.env'
    if not runtime.exists():
        values = read_env(ROOT / 'ai-service/.env')
        values.update(read_env(ROOT / 'backend-eng/.env.backend'))
        values['EMAIL_VERIFICATION_ENABLED'] = 'false'
        values['AI_ROLLOUT_MODE'] = 'new'
        runtime.write_text(''.join(f'{name}={value}\n' for name, value in sorted(values.items())), encoding='utf-8')
        runtime.chmod(0o600)
        print('Created private docker/local/runtime.env; no credentials printed.')
    seed = LOCAL / 'router-seed'
    seed.mkdir(exist_ok=True)
    appdata = Path(os.getenv('APPDATA', str(Path.home() / '.config')))
    candidates = [appdata / '9router/db/data.sqlite', Path.home() / '.9router/db/data.sqlite']
    source = next((path for path in candidates if path.is_file()), None)
    target = seed / 'data.sqlite'
    if source and not target.exists():
        with sqlite3.connect(source.resolve().as_uri() + '?mode=ro', uri=True) as original:
            with sqlite3.connect(target) as snapshot:
                original.backup(snapshot)
        target.chmod(0o600)
        print('Saved private 9Router provider configuration for first startup.')
    elif not source and not target.exists():
        print('No local 9Router DB found. Configure providers at http://localhost:20129 after startup.')


if __name__ == '__main__':
    main()
