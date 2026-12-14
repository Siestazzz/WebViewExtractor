#!/usr/bin/env python3
"""Fresh parallel APK runs; each child has its own CPU set, heap and watchdog."""
import argparse,concurrent.futures,hashlib,json,os,pathlib,platform,re,shutil,subprocess,time

def validate_limits(target,hard,watchdog):
    if not 0 < target <= hard < watchdog:
        raise ValueError('Require 0 < target-seconds <= hard-seconds < watchdog-seconds')

def command(jar,apk,directory,assigned,target,hard,watchdog):
    return ['/usr/bin/time','-v','-o',str(directory/'resources.txt'),'timeout','--signal=TERM','--kill-after=2',str(watchdog),'taskset','-c',','.join(map(str,assigned)),'java','-Xmx16g','-XX:ActiveProcessorCount=8','-jar',str(jar),'--apkpath',str(apk),'--out',str(directory),'--target-seconds',str(target),'--hard-seconds',str(hard)]

def snapshot_jar(source, out):
    with source.open('rb') as stream:
        expected = hashlib.file_digest(stream, 'sha256').hexdigest()
    destination = out / 'analyzer.jar'
    shutil.copyfile(source, destination)
    with destination.open('rb') as stream:
        actual = hashlib.file_digest(stream, 'sha256').hexdigest()
    if actual != expected:
        destination.unlink()
        raise ValueError('JAR changed while creating benchmark snapshot; finish building first')
    destination.chmod(0o444)
    return destination

def main():
    p=argparse.ArgumentParser();p.add_argument('--samples',required=True);p.add_argument('--jar',required=True);p.add_argument('--out',required=True)
    p.add_argument('--target-seconds',type=int,default=300);p.add_argument('--hard-seconds',type=int,default=595);p.add_argument('--watchdog-seconds',type=int,default=600)
    a=p.parse_args()
    try:validate_limits(a.target_seconds,a.hard_seconds,a.watchdog_seconds)
    except ValueError as e:p.error(str(e))
    root=pathlib.Path(__file__).resolve().parents[1];jar=pathlib.Path(a.jar).resolve();out=pathlib.Path(a.out).resolve()
    if out.exists() and any(out.iterdir()):p.error('Output directory must be empty: refusing to mix fresh runs with old reports')
    samples=json.loads(pathlib.Path(a.samples).read_text());cpus=sorted(os.sched_getaffinity(0))
    if not samples or len({s['package'] for s in samples})!=len(samples):p.error('Need a nonempty sample list with unique packages')
    if len(cpus)<8*len(samples):p.error('Need eight separate logical CPUs per APK for this benchmark')
    out.mkdir(parents=True,exist_ok=True)
    source_jar=jar;jar=snapshot_jar(source_jar,out)
    env=dict(os.environ,ANDROID_HOME=os.environ.get('ANDROID_HOME','/home/d3008/phy/workspace/languages/Android/Sdk'))
    environment=dict(mode='parallel; not comparable to isolated serial measurements',platform=platform.platform(),jar=str(jar),jar_sha256=hashlib.file_digest(jar.open('rb'),'sha256').hexdigest(),java=subprocess.run(['java','-version'],capture_output=True,text=True).stderr)
    environment['source_jar']=str(source_jar)
    environment['webview_flow']=os.environ.get('WEBVIEW_FLOW','dex')
    environment.update(target_seconds=a.target_seconds,hard_seconds=a.hard_seconds,watchdog_seconds=a.watchdog_seconds,watchdog_kill_grace_seconds=2,samples_sha256=hashlib.sha256(pathlib.Path(a.samples).read_bytes()).hexdigest())
    (out/'environment.json').write_text(json.dumps(environment,indent=2)+'\n')
    def run(item):
        i,sample=item;directory=out/sample['package'];directory.mkdir(exist_ok=True);assigned=cpus[i*8:i*8+8]
        cmd=command(jar,root/sample['local'],directory,assigned,a.target_seconds,a.hard_seconds,a.watchdog_seconds)
        start=time.monotonic()
        with (directory/'run.log').open('w') as log:code=subprocess.call(cmd,cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT)
        row=dict(package=sample['package'],seconds=time.monotonic()-start,exit_code=code,cpus=assigned,heap_gib=16,command=cmd)
        row['within_target']=row['seconds']<=a.target_seconds
        report=directory/'capabilities.compact.json'
        if report.exists():
            try:
                data=json.loads(report.read_text());row.update(status=data['metadata'].get('status'),counts=data['counts'],metadata=data['metadata'],compact_bytes=report.stat().st_size,full_bytes=(directory/'capabilities.json').stat().st_size)
            except (OSError,ValueError,KeyError,TypeError) as e:row['report_error']=type(e).__name__+': '+str(e)
        else:row['report_error']='compact report missing'
        resource=(directory/'resources.txt').read_text();rss=re.search(r'Maximum resident set size \(kbytes\): (\d+)',resource);row['peak_rss_kib']=int(rss[1]) if rss else None
        return row
    results=[]
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(samples)) as pool:
        for future in concurrent.futures.as_completed([pool.submit(run,item) for item in enumerate(samples)]):
            row=future.result();results.append(row);print(json.dumps(row),flush=True)
            tmp=out/'summary.json.tmp';tmp.write_text(json.dumps(sorted(results,key=lambda x:x['package']),indent=2)+'\n');tmp.replace(out/'summary.json')
if __name__=='__main__':main()
