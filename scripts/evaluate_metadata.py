#!/usr/bin/env python3
"""Activity-scoped metadata audit. Candidate matches do not prove instance identity."""
import argparse
import hashlib
import json
import pathlib
import re

PRIMITIVES = dict(zip('VZBSCIJFD', ['void', 'boolean', 'byte', 'short', 'char', 'int', 'long', 'float', 'double']))

def parameter_names(descriptors):
    tokens = re.findall(r'\[*L[^;]+;|\[*[VZBSCIJFD]', descriptors)
    if ''.join(tokens) != descriptors:
        return None
    result = []
    for token in tokens:
        dims = len(token) - len(token.lstrip('['))
        base = token[dims:]
        name = base[1:-1].replace('/', '.') if base.startswith('L') else PRIMITIVES[base]
        result.append(name + '[]' * dims)
    return result

def class_matches(actual, expected):
    return actual == expected or ('.' not in expected and actual.endswith('.' + expected))

def normalized(value):
    return str(value).lower() if isinstance(value, bool) else str(value)

def matches(text, category, fact):
    signature = text.split(' [', 1)[0]
    if category == 'settings':
        if fact.get('kind') != 'setting':
            return False
        if text.startswith('L'):
            api, raw = text.split(' = ', 1)
            return fact.get('api') == api and set(map(normalized, json.loads(raw))).issubset(set(map(normalized, fact.get('values', []))))
        owner_method, raw = text.split('(', 1)
        owner, method = owner_method.rsplit('.', 1)
        declared, sep, descriptor = fact.get('api', '').partition(';->')
        if not sep or not class_matches(declared.removeprefix('L').replace('/', '.'), owner) or not descriptor.startswith(method + '('):
            return False
        value = raw[:-1]
        return fact.get('name') == method and (value == '...' or value in set(map(normalized, fact.get('values', []))))
    kinds = {'bridge', 'message_bridge'} if category == 'bridges' else {'callback'}
    if fact.get('kind') not in kinds:
        return False
    if signature.startswith('L') and '->' not in signature:
        return fact.get('implementation') == signature[1:-1].replace('/', '.')
    if not signature.startswith('L') and '.' not in signature and '(' not in signature:
        return class_matches(fact.get('implementation') or '', signature)
    for member in fact.get('members', []):
        actual = member.get('signature', '')
        if signature.startswith('L'):
            if actual == signature or signature.endswith(')') and actual.startswith(signature):
                return True
            continue
        if '.' not in signature or ';->' not in actual:
            continue
        head = signature.split('(', 1)[0]
        owner, name = head.rsplit('.', 1)
        actual_owner, actual_method = actual.split(';->', 1)
        if not class_matches(actual_owner[1:].replace('/', '.'), owner) or actual_method.split('(', 1)[0] != name:
            continue
        if '(' not in signature:
            return True
        expected = signature.split('(', 1)[1].removesuffix(')')
        expected = [] if not expected else expected.split(',')
        parameters = parameter_names(actual_method.split('(', 1)[1].split(')', 1)[0])
        if parameters is not None and len(parameters) == len(expected) and all(class_matches(a, e.strip()) for a, e in zip(parameters, expected)):
            return True
    return False

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--metadata', default='docs/validation/metadata-api-index/METADATA_ACTIVITY_CAPABILITIES.json')
    parser.add_argument('--runs', required=True)
    parser.add_argument('--out', required=True)
    args = parser.parse_args()
    metadata_path = pathlib.Path(args.metadata)
    metadata = json.loads(metadata_path.read_text())
    rows, inputs = [], {}
    for package, activities in metadata.items():
        path = pathlib.Path(args.runs) / package / 'capabilities.json'
        report = json.loads(path.read_text())
        if report.get('package') != package:
            raise ValueError(f'Unexpected package in {path}')
        hosts = {entry['activity']: entry for entry in report['activities']}
        if len(hosts) != len(report['activities']):
            raise ValueError(f'Duplicate Activity in {path}')
        inputs[package] = dict(report_sha256=hashlib.sha256(path.read_bytes()).hexdigest(), apk_sha256=report['apk_sha256'], status=report['status'])
        for activity, categories in activities.items():
            facts = hosts.get(activity, {}).get('facts', [])
            for category, capabilities in categories.items():
                for capability in dict.fromkeys(capabilities):
                    hits = [f for f in facts if matches(capability, category, f)]
                    rows.append(dict(package=package, activity=activity, category=category, capability=capability, matched=bool(hits), matching_facts=len(hits), webview_ids=sorted({str(f.get('webview', {}).get('id')) for f in hits}), binding_statuses=sorted({str(f.get('binding_status')) for f in hits})))
    result = dict(metadata_sha256=hashlib.sha256(metadata_path.read_bytes()).hexdigest(), inputs=inputs, expected=len(rows), matched=sum(r['matched'] for r in rows), rows=rows, note='Full Activity matching; candidates included; no proof of exact instance or runtime coexistence. Unspecified return types accepted, explicit parameter lists preserved. Descriptive labels remain unmatched.')
    pathlib.Path(args.out).write_text(json.dumps(result, indent=2, ensure_ascii=False) + '\n')
    print(f"{result['matched']}/{result['expected']}")

if __name__ == '__main__':
    main()
