import json
from pathlib import Path
import tempfile
import unittest

from score_batch import digest, score_batch

class TestBatch(unittest.TestCase):
    def test_two_independent_scores_and_input_checks(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'demo').mkdir()
            jar = root / 'analyzer.jar'
            jar.write_bytes(b'fixture')
            (root / 'environment.json').write_text(json.dumps(dict(jar_sha256=digest(jar))))
            row = dict(package='demo', seconds=1, exit_code=0)
            summary = root / 'summary.json'
            summary.write_text(json.dumps([row]))
            metadata = root / 'meta.json'
            metadata.write_text(json.dumps({'demo': {'A': {'bridges': ['B']}}}))
            report = root / 'demo/capabilities.json'
            fact = dict(kind='bridge', registration_name='demo', implementation='x.B', members=[])
            data = dict(package='demo', status='partial', apk_sha256='fixture',
                        activities=[dict(activity='A', facts=[fact])])
            report.write_text(json.dumps(data))
            truth = [dict(kind='bridge', name='demo'), dict(kind='setting', name='set',
                    value_kind='runtime_expression'), dict(kind='callback', name='cb')]
            (root / 'one.jsonl').write_text('\n'.join(json.dumps(dict(apk_sha256='fixture',
                    activity='A', **g)) for g in truth))
            score_batch(root, root, metadata)
            score = json.loads((root / 'batch-score.json').read_text())['rows'][0]
            self.assertEqual(score['metadata_hits'], 1)
            self.assertEqual(score['missing_by_status']['setting'], {'unscorable': 1})
            self.assertFalse(score['all_three_at_80'])
            self.assertEqual(score['bounds']['setting']['max_possible'], 1)
            summary.write_text(json.dumps([row, row]))
            with self.assertRaisesRegex(ValueError, 'one run'):
                score_batch(root, root, metadata)
            jar.write_bytes(b'other')
            with self.assertRaisesRegex(ValueError, 'checksum'):
                score_batch(root, root, metadata)
