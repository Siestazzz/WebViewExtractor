#!/usr/bin/env python3
"""Check exported counts and that every detailed host/receiver is preserved."""
import argparse,json,pathlib,collections
from compact_layout import flatten
def descriptor(name):
 if not name or name=='unknown':return 'unknown'
 return name if name.startswith('L') and name.endswith(';') else 'L'+name.replace('.','/')+';'

def verify_callbacks(host,full,index,used):
 expected=collections.defaultdict(set)
 for fact in full['facts']:
  if fact['kind']!='callback':continue
  impl=descriptor(fact.get('implementation'))
  group=descriptor(fact['webview'].get('type'))
  members=frozenset(m['signature'] for m in fact.get('members',[]) if m.get('signature') not in (None,'unknown'))
  expected[group].add((impl,members))
 for view in host['webviews']:
  actual=set()
  signatures=set()
  for impl,ids in view['callbacks'].items():
   assert ids and ids==sorted(set(ids)),path
   for i in ids:
    assert type(i) is int and 0<=i<len(index[impl]),path
    members=index[impl][i]
    assert members==sorted(set(members)),path
    actual.add((impl,frozenset(members)))
    used.add((impl,i))
    signatures.update(members or [impl])
  assert actual==expected[view['signature']],(path,host['signature'],view['signature'])
  assert len(signatures)==view['counts']['callbacks'],path

p=argparse.ArgumentParser();p.add_argument('batch');a=p.parse_args();results=[]
paths=sorted(pathlib.Path(a.batch).glob('*/capabilities.compact.json'))
if not paths:raise SystemExit('No compact reports found')
for path in paths:
 c=flatten(json.loads(path.read_text()));f=json.loads(path.with_name('capabilities.json').read_text())
 assert c['metadata']['status']==f['status'],path
 assert len(c['activities'])==len(f['activities']),path
 sums=dict(activities=len(c['activities']),webviews=0,bridges=0,settings=0,callbacks=0)
 full_hosts={'L'+x['activity'].replace('.','/')+';':x for x in f['activities']}
 signatures=[x['signature'] for x in c['activities']]
 assert len(full_hosts)==len(f['activities']),path
 assert len(signatures)==len(set(signatures)) and set(signatures)==set(full_hosts),path
 def rank(x):return (-x['counts']['bridges'],-x['counts']['callbacks'],-x['counts']['settings'],x['signature'])
 if c['metadata'].get('schema_version',1)>=2:assert c['activities']==sorted(c['activities'],key=rank),path
 variants=c['metadata'].get('schema_version')==7
 indexed=variants or c['metadata'].get('schema_version')==6
 used=set()
 owners=set()
 for host in c['activities']:
  full=full_hosts[host['signature']]
  if variants:verify_callbacks(host,full,c['callback_methods'],used)
  if c['metadata'].get('schema_version',1)>=2:assert host['webviews']==sorted(host['webviews'],key=rank),path
  ids={json.dumps(x['webview'],sort_keys=True) for x in full['facts']}
  if indexed:
   actual=collections.Counter()
   for raw in ids:
    t=json.loads(raw).get('type','unknown')
    actual[t if t=='unknown' or t.startswith('L') and t.endswith(';') else 'L'+t.replace('.','/')+';']+=1
   assert len(host['webviews'])==len(actual) and {v['signature']:v['merged_count'] for v in host['webviews']}==actual,path
   assert host['original_counts']['webviews']==len(ids),path
  else:assert len(host['webviews'])==len(ids),(path,host['signature'])
  totals=dict(activities=1,webviews=len(ids),bridges=0,settings=0,callbacks=0)
  if indexed:
   totals.pop('activities')
   totals['webviews']=len(host['webviews'])
  for view in host['webviews']:
   for key in ('bridges','settings','callbacks'):
    if variants and key=='callbacks':
     totals[key]+=view['counts'][key]
     continue
    n=len(view[key])
    if indexed and key!='settings':
     owners.update(view[key])
     assert n<=view['counts'][key],path
    else:assert n==view['counts'][key],path
    if indexed and key=='settings':
     for line in view[key]:assert isinstance(json.loads(line.split(' = ',1)[1]),list),path
    assert len({json.dumps(x,sort_keys=True) for x in view[key]})==n,path
    totals[key]+=view['counts'][key]
  assert totals==host['counts'],path
  for key in ('webviews','bridges','settings','callbacks'):sums[key]+=totals[key]
 assert sums==c['counts'],path
 if c['metadata'].get('schema_version',1)>=2:
  count_path=path.with_name('capabilities.counts.json')
  count=json.loads(count_path.read_text());expected=json.loads(json.dumps(c))
  if variants:
   index=expected.pop('callback_methods')
   assert used=={(impl,i) for impl,sets in index.items() for i in range(len(sets))},path
   for sets in index.values():assert sets and len(sets)==len(set(map(tuple,sets))),path
  if indexed:
   assert owners==set(expected.pop('methods')),path
   for methods in c['methods'].values():assert methods==sorted(set(methods)),path
   expected['metadata'].pop('layout')
  expected['metadata']['projection']='counts_only'
  for host in expected['activities']:
   for view in host['webviews']:
    for key in ('bridges','settings','callbacks'):view.pop(key)
  assert count==expected,count_path
  assert '\n  ' in count_path.read_text(),count_path
 results.append(dict(package=c['metadata']['package'],checks='PASS',counts=sums))
print(json.dumps(results,indent=2))
