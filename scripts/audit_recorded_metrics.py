"""Cross-check recorded benchmark aggregates without parsing APKs or vulnerability data."""
import hashlib
import json
from pathlib import Path
from compact_layout import flatten

ROOT = Path(__file__).resolve().parents[1]
DOC = ROOT / 'docs/validation/metadata-180'
CATEGORIES = ('bridge', 'callback', 'setting')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def verify_exports(row, report):
    """Check every export, including APKs with no compatible recall oracle."""
    package = row['package']
    full = json.loads(report.read_bytes())
    compact = json.loads(report.with_name('capabilities.compact.json').read_bytes())
    counts = json.loads(report.with_name('capabilities.counts.json').read_bytes())
    flatten(compact)
    meta = dict(row['metadata'])
    if meta.get('schema_version') == 3:
        meta['schema_version'] = 2
    if (row['status'] != meta['status'] or meta['package'] != package
            or any(full[key] != meta[key] for key in ('package', 'apk_sha256', 'version', 'status'))
            or len(full['activities']) != row['counts']['activities']):
        raise ValueError(f'Full report mismatch for {package}')
    del full
    fields = ('bridges', 'callbacks', 'settings')
    total = dict.fromkeys(row['counts'], 0)
    for activity in compact['activities']:
        subtotal = dict(activities=1, webviews=0, bridges=0, callbacks=0, settings=0)
        for view in activity['webviews']:
            sizes = dict(activities=0, webviews=1)
            for field in fields:
                entries = view.pop(field)
                if not isinstance(entries, list):
                    raise ValueError(f'Invalid list for {package}')
                sizes[field] = len(entries)
            if sizes != view['counts']:
                raise ValueError(f'WebView totals mismatch for {package}')
            for key, value in sizes.items():
                subtotal[key] += value
        if subtotal != activity['counts']:
            raise ValueError(f'Activity totals mismatch for {package}')
        for key, value in subtotal.items():
            total[key] += value
    if counts['metadata'].pop('projection', None) != 'counts_only':
        raise ValueError(f'Invalid projection for {package}')
    if compact != counts or total != compact['counts'] or total != row['counts'] or compact['metadata'] != meta:
        raise ValueError(f'Compact/counts export mismatch for {package}')


def audit(version):
    rows = json.loads((DOC / f'{version}-results.json').read_text())
    run = ROOT / 'test/runs' / f'metadata180-{version}'
    if rows != json.loads((run / 'summary.json').read_text()):
        raise ValueError(f'Archived summary differs from original batch for {version}')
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
        report = run / package / 'capabilities.json'
        verify_exports(row, report)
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
