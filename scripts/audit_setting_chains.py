#!/usr/bin/env python3
"""Compare simple source getter chains to DEX syntax. Never changes scores."""
import argparse
import hashlib
import json
from pathlib import Path
import re

IDENT = r'[A-Za-z_$][A-Za-z0-9_$]*'
CHAIN = rf'(?:this\.)?{IDENT}\(\)(?:\.{IDENT}\(\))*'

def source_chain(row):
    name = re.escape(row['name'])
    statement = re.compile(rf'{IDENT}\.{name}\(({CHAIN})\);')
    raw = row.get('source_expression') or ''
    match = statement.fullmatch(raw)
    chain = match[1] if match else raw
    if not re.fullmatch(CHAIN, chain):
        return None
    return chain.removeprefix('this.')

def corroborates(row, fact, chain, owner):
    if fact.get('kind') != 'setting' or fact.get('activity') != row['activity']:
        return False
    if not row.get('normalized_api') or fact.get('api') != row['normalized_api']:
        return False
    if not fact.get('site', '').startswith(owner + '->'):
        return False
    constraint = row.get('webview_constraint')
    if constraint is not None and fact.get('webview', {}).get('type') not in constraint.get('types', []):
        return False
    parts = []
    for signature in fact.get('symbolic_this_call_chain', []):
        match = re.fullmatch(rf'L[^;]+;->({IDENT}\(\))(?:\[*(?:L[^;]+;|[ZBSCIJFD]))', signature)
        if not match:
            return False
        parts.append(match[1])
    return bool(parts) and '.'.join(parts) == chain

def audit(report, oracle, root):
    by_host = {a['activity']: a['facts'] for a in report['activities']}
    for number, line in enumerate(oracle.read_text().splitlines(), 1):
        row = json.loads(line)
        if row.get('apk_sha256') != report['apk_sha256']:
            raise ValueError('APK hash mismatch')
        if row['kind'] != 'setting' or row.get('value_kind') != 'runtime_expression':
            continue
        chain = source_chain(row)
        if not chain or row.get('positive_acceptance') is False or 'unknown' in row.get('binding_status', ''):
            continue
        for evidence in row['evidence']:
            relative = Path(evidence['file'])
            path = (root / relative).resolve()
            if not path.is_relative_to(root.resolve()) or not relative.is_relative_to('sources'):
                raise ValueError('Source path outside source tree')
            data = path.read_bytes()
            if hashlib.sha256(data).hexdigest() != evidence['sha256']:
                raise ValueError(f'Source checksum mismatch for {relative}')
            text = data.decode().splitlines()[evidence['line'] - 1].strip()
            if text != evidence['text'].strip() or not re.fullmatch(rf"{IDENT}\.{re.escape(row['name'])}\((?:this\.)?{re.escape(chain)}\);", text):
                continue
            owner = 'L' + relative.relative_to('sources').with_suffix('').as_posix() + ';'
            sites = sorted({fact['site'] for fact in by_host.get(row['activity'], [])
                            if corroborates(row, fact, chain, owner)})
            if sites:
                yield dict(oracle_line=number, activity=row['activity'], api=row['normalized_api'],
                           expression=chain, sites=sites, source=evidence)
                break

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ('report', 'oracle', 'source', 'out'):
        parser.add_argument('--' + key, required=True, type=Path)
    args = parser.parse_args()
    report = json.loads(args.report.read_text())
    rows = list(audit(report, args.oracle, args.source))
    args.out.write_text(json.dumps(dict(apk_sha256=report['apk_sha256'], rows=rows,
        note='Syntax only. No runtime value, instance identity, or recall credit.'), indent=2) + '\n')
    print(len(rows))
