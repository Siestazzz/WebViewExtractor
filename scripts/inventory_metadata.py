#!/usr/bin/env python3
"""Read-only acceptance references. Never input to the production analyzer.

Metadata method mentions are not verified capabilities or host bindings. Retain
source pointers, including repeated mentions, without copying exploit narratives.
"""
import argparse
import hashlib
import json
from pathlib import Path


def references(sample, metadata):
    rows = []
    for group_index, group in enumerate(metadata.get('vuln_types', [])):
        for method_index, raw in enumerate(group.get('methods', [])):
            # Metadata sometimes appends explanatory prose to a method reference.
            reference = raw.split(' — ', 1)[0].strip() if isinstance(raw, str) else None
            rows.append(dict(package=sample['package'], apk_sha256=sample['sha256'],
                             metadata_sha256=sample['metadata_sha256'],
                             source_pointer=f'/vuln_types/{group_index}/methods/{method_index}',
                             reference=reference,
                             status='requires_capability_and_binding_review',
                             capability_kind=None, activity=None, webview=None,
                             note='A mention does not prove an exposed endpoint, a setting value, or a host binding.'))
    return rows


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--samples', required=True)
    p.add_argument('--out', required=True)
    a = p.parse_args()
    rows = []
    for sample in json.loads(Path(a.samples).read_text()):
        data = Path(sample['metadata']).read_bytes()
        if hashlib.sha256(data).hexdigest() != sample['metadata_sha256']:
            raise ValueError('Metadata hash changed: ' + sample['package'])
        metadata = json.loads(data)
        if metadata['package_name'] != sample['package']:
            raise ValueError('Metadata package mismatch: ' + sample['package'])
        rows.extend(references(sample, metadata))
    Path(a.out).write_text(''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in rows))
    print(f'{len(rows)} source mentions inventoried; none automatically marked as covered')


if __name__ == '__main__':
    main()
