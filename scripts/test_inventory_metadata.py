import unittest
from inventory_metadata import references


class MetadataInventoryTest(unittest.TestCase):
    def test_mentions_are_not_capability_or_host_proofs(self):
        sample = dict(package='example', sha256='apk', metadata_sha256='metadata')
        data = dict(root_cause='not copied', affected_activity=['NotProof'],
                    vuln_types=[dict(methods=['Example.init() — prose', 'Example.init()', 7])])
        rows = references(sample, data)
        self.assertEqual(len(rows), 3)
        self.assertEqual(rows[0]['reference'], 'Example.init()')
        self.assertEqual(rows[1]['source_pointer'], '/vuln_types/0/methods/1')
        self.assertIsNone(rows[2]['reference'])
        for row in rows:
            self.assertIsNone(row['activity'])
            self.assertIsNone(row['capability_kind'])
            self.assertEqual(row['status'], 'requires_capability_and_binding_review')
            self.assertNotIn('root_cause', row)
