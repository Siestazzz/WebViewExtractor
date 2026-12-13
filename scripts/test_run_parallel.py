import pathlib
import unittest
import tempfile
from run_parallel import command,validate_limits,snapshot_jar

class BenchmarkLimitsTest(unittest.TestCase):
    def test_snapshot_survives_source_rebuild(self):
        with tempfile.TemporaryDirectory() as directory:
            root=pathlib.Path(directory);source=root/'build.jar';out=root/'run';out.mkdir()
            source.write_bytes(b'original jar')
            snapshot=snapshot_jar(source,out)
            source.write_bytes(b'new build')
            self.assertEqual(snapshot.read_bytes(),b'original jar')
            self.assertNotEqual(source.stat().st_ino,snapshot.stat().st_ino)

    def test_deadline_order(self):
        for limits in [(180,175,178),(0,175,178),(180,180,180),(-1,175,178)]:
            with self.assertRaises(ValueError):validate_limits(*limits)
        validate_limits(170,175,178)
        validate_limits(300,595,600)

    def test_argv_keeps_paths_and_deadlines_distinct(self):
        args=command(pathlib.Path('/tmp/a b.jar'),pathlib.Path('/tmp/中文 app.apk'),pathlib.Path('/tmp/out path'),list(range(8)),170,175,178)
        self.assertEqual(args[args.index('--target-seconds')+1],'170')
        self.assertEqual(args[args.index('--hard-seconds')+1],'175')
        self.assertEqual(args[args.index('--kill-after=2')+1],'178')
        self.assertEqual(args[args.index('--apkpath')+1],'/tmp/中文 app.apk')
        self.assertIn('-Xmx16g',args)
        self.assertEqual(args[args.index('-c')+1],'0,1,2,3,4,5,6,7')

if __name__=='__main__':unittest.main()
