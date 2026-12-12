"""Cross-check recorded benchmark aggregates without parsing APKs or vulnerability data."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOC = ROOT / 'docs/validation/metadata-180'
CATEGORIES = ('bridge', 'callback', 'setting')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def audit(version):
    rows = json.loads((DOC / f'{version}-results.json').read_text())
    scores = {}
    for path in (DOC / f'{version}-replay').glob('*.json'):
        data = json.loads(path.read_text())
        key = data['apk_sha256']
        if key in scores or data['scorer_sha256'] != digest(ROOT / 'scripts/evaluate.py'):
            raise ValueError(f'Duplicate score or scorer mismatch in {path}')
        if data['oracle_sha256'] != digest(ROOT / data['oracle_file']):
            raise ValueError(f'Oracle checksum mismatch in {path}')
        scores[key] = data
    if len(rows) != 10 or len({r['package'] for r in rows}) != 10:
        raise ValueError('Ten distinct packages required')
    results = []
    for row in rows:
        meta = row['metadata']
        package = row['package']
        if meta['package'] != package:
            raise ValueError(package)
        score = scores.pop(meta['apk_sha256'], None)
        report = ROOT / 'test/runs' / f'metadata180-{version}' / package / 'capabilities.json'
        timed = (row['exit_code'] == 0 and 0 < row['seconds'] <= 180
                 and row['status'] in ('partial', 'complete') and row['counts']['activities'] > 0)
        passed = []
        if score:
            if digest(report) != score['report_sha256'] or row['status'] != score['report_status']:
                raise ValueError(f'Report mismatch for {package}')
            for kind in CATEGORIES:
                metric = score['metrics'][kind]
                n, hits = metric['expected'], metric['matched']
                if not 0 <= metric['explicit_matched'] <= hits <= n or n <= 0:
                    raise ValueError(f'Invalid counts for {package}')
                passed.append(5 * hits >= 4 * n)
        results.append((package, timed, passed))
    if scores:
        raise ValueError('Unmatched score records')
    return results


if __name__ == '__main__':
    for version in ('baseline', 'contract-cache', 'hierarchy'):
        results = audit(version)
        valid = [flags for _, _, flags in results if flags]
        print(version, 'timely', sum(t for _, t, _ in results), 'scored', len(valid),
              'per category', [sum(column) for column in zip(*valid)],
              'all three and timely', [p for p, t, flags in results if t and flags and all(flags)])
