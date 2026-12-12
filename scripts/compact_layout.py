"""Restore flat v2 signature lists for existing readers and count checks."""
def flatten(report):
    meta = report['metadata']
    if meta.get('schema_version') != 3:
        return report
    for host in report['activities']:
        for view in host['webviews']:
            for key in ('bridges', 'callbacks'):
                signatures = []
                for owner, members in view[key].items():
                    if not isinstance(members, list):
                        raise ValueError('Expected method array')
                    for member in members or [None]:
                        signatures.append(owner if member is None else owner + '->' + member)
                view[key] = signatures
    meta['schema_version'] = 2
    return report
