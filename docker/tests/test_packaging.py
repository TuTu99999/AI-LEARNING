import importlib.util
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]


def load(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / 'docker' / f'{name}.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


bootstrap = load('bootstrap')
prepare = load('prepare')


class PackagingTest(unittest.TestCase):
    def test_restart_keeps_secrets_database_and_router_state(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for folder in ('secrets', 'mysql', 'router/db', 'bundle'):
                (root / folder).mkdir(parents=True)
            for filename in ('schema.sql', 'demo-data.sql'):
                (root / 'bundle' / filename).write_text('SELECT 1;')
            seed = root / 'router-seed.sqlite'
            seed.write_bytes(b'initial router configuration')
            with patch.dict(os.environ, {}, clear=True), patch.object(bootstrap, 'execute') as execute:
                bootstrap.initialize(root, root / 'bundle', root / 'runtime-env', seed)
                saved = json.loads((root / 'secrets/settings.json').read_text())
                self.assertGreaterEqual(len(saved['JWT_KEY']), 64)
                self.assertEqual(execute.call_count, 3)
                (root / 'router/db/data.sqlite').write_bytes(b'updated provider configuration')
                bootstrap.initialize(root, root / 'bundle', root / 'runtime-env', seed)
                self.assertEqual(execute.call_count, 4, 'Restart must not re-import and overwrite user data')
                self.assertEqual(json.loads((root / 'secrets/settings.json').read_text()), saved)
                self.assertEqual((root / 'router/db/data.sqlite').read_bytes(), b'updated provider configuration')

    def test_database_password_is_quoted_for_sql(self):
        self.assertEqual(bootstrap.sql("a'b\\c"), "'a''b\\\\c'")

    def test_runtime_env_uses_allowlist_and_preserves_literal_key_characters(self):
        with tempfile.TemporaryDirectory() as directory:
            env_file = Path(directory) / '.env'
            env_file.write_text('OPENAI_API_KEY="literal$#key"\nDB_URL=host-private-database\nUNRELATED_SECRET=hidden\n')
            self.assertEqual(prepare.read_env(env_file), {'OPENAI_API_KEY': 'literal$#key'})

    def test_bundled_data_contains_only_exam_content(self):
        import re
        seed = (ROOT / 'docker/demo-data.sql').read_text(encoding='utf-8')
        tables = set(re.findall(r'INSERT INTO `([^`]+)`', seed))
        self.assertEqual(tables, {'exams', 'exam_parts', 'questions', 'options'})


if __name__ == '__main__':
    unittest.main()
