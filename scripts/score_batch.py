#!/usr/bin/env python3
"""Replay the two independent audits for a frozen parallel run."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
VALIDATION = HERE.parent / 'docs/validation'
CATEGORIES = ('bridge', 'callback', 'setting')

def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

def missing_by_status(coverage, missing):
    """Separate unsupported oracle entries from traversal progress. Status is not a cause."""
    states = {a['activity']: a['status'] for a in coverage}
    counts = {k: Counter() for k in CATEGORIES}
    for failure in missing:
        kind = failure['kind']
        if kind.startswith('bridge') or kind == 'message_handler':
            kind = 'bridge'
        elif kind == 'callback_registration':
            kind = 'callback'
        if kind not in counts:
            continue
        status = states.get(failure['activity'], 'absent_from_coverage')
        counts[kind]['unscorable' if failure['reason'] == 'unscorable_oracle' else status] += 1
    return counts

def score_batch(root, oracle_dir, metadata):
    env = json.loads((root / 'environment.json').read_text())
    if digest(root / 'analyzer.jar') != env['jar_sha256']:
        raise ValueError('Frozen analyzer checksum mismatch')
    rows = json.loads((root / 'summary.json').read_text())
    packages = json.loads(metadata.read_text())
    if len(rows) != len(packages) or {r['package'] for r in rows} != set(packages):
        raise ValueError('Expected one run per metadata package')
    oracles = {}
    for path in oracle_dir.glob('*.jsonl'):
        with path.open() as stream:
            key = json.loads(next(stream))['apk_sha256']
        if key in oracles:
            raise ValueError(f'Ambiguous oracle for {key}')
        oracles[key] = path
    audit = root / 'metadata-score.json'
    subprocess.run([sys.executable, HERE / 'evaluate_metadata.py', '--metadata', metadata,
                    '--runs', root, '--out', audit], check=True)
    result = json.loads(audit.read_text())
    scores = []
    for row in rows:
        package = row['package']
        identity = result['inputs'][package]
        folder = root / package
        oracle = oracles[identity['apk_sha256']]
        report = folder / 'capabilities.json'
        output = folder / 'score.json'
        subprocess.run([sys.executable, HERE / 'evaluate.py', '--report', report,
                        '--oracle', oracle, '--out', output], check=True, stdout=subprocess.DEVNULL)
        score = json.loads(output.read_text())
        if not (score['report_sha256'] == identity['report_sha256'] == digest(report)
                and score['oracle_sha256'] == digest(oracle)):
            raise ValueError(f'Inputs changed during evaluation for {package}')
        coverage = json.loads(report.read_text()).get('activity_coverage', [])
        missing = missing_by_status(coverage, score['missing'])
        metrics = score['metrics']
        for category in CATEGORIES:
            if sum(missing[category].values()) + metrics[category]['matched'] != metrics[category]['expected']:
                raise ValueError(f'Incomplete missing count for {package} {category}')
        bounds = score['recall_bounds']
        hits = [r['matched'] for r in result['rows'] if r['package'] == package]
        passed = all(metrics[k]['expected'] > 0 and metrics[k]['matched'] >= bounds[k]['required_for_80']
                     for k in CATEGORIES)
        scores.append(dict(package=package, name=oracle.stem, seconds=row['seconds'],
                           exit_code=row['exit_code'], status=identity['status'], metrics=metrics,
                           bounds=bounds, missing_by_status=missing, metadata_hits=sum(hits), metadata_count=len(hits),
                           all_three_at_80=passed, report_sha256=score['report_sha256'],
                           oracle_sha256=score['oracle_sha256'], apk_sha256=identity['apk_sha256']))
        print(oracle.stem, round(row['seconds'], 2), row['exit_code'], identity['status'],
              *(f"{metrics[k]['matched']}/{metrics[k]['expected']}" for k in CATEGORIES),
              f"{sum(hits)}/{len(hits)}", flush=True)
    (root / 'batch-score.json').write_text(json.dumps(dict(jar_sha256=env['jar_sha256'],
        metadata_sha256=result['metadata_sha256'], rows=scores), indent=2) + '\n')

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('--oracle-dir', type=Path, default=VALIDATION / 'generic-v21-reviewed-facts')
    parser.add_argument('--metadata', type=Path, default=VALIDATION / 'metadata-api-index/METADATA_ACTIVITY_CAPABILITIES.json')
    args = parser.parse_args()
    score_batch(args.root, args.oracle_dir, args.metadata)
