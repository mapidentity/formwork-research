#!/usr/bin/env python3
"""After an edit that carried a repair note: is the next action on the same file a read?
Compared with edits that carried none. Runs of E08 (check, repl, full) and E08b (auto, auto-repl).

  python3 scripts/reread_after_repair.py
"""
import json,glob,os,re,collections
import repo
MOD=re.compile(r"sed\s+-i|>\s*\S|python|perl\s+-[pi]|tee |\bmv\b|\brm\b|cat\s*>|apply_patch|patch ")
def classify(ev, base, path):
    n=ev.get('name'); a=ev.get('args') or {}
    p=a.get('path') or ''
    if n=='read' and os.path.basename(p)==base: return 'read'
    if n in ('edit','write') and os.path.basename(p)==base: return 'modify'
    if n in ('clj_replace_form','clj_insert_form') and os.path.basename(a.get('path') or a.get('file') or '')==base: return 'modify'
    if n=='bash' and base in (a.get('command') or ''):
        return 'modify' if MOD.search(a.get('command') or '') else 'read'
    return None
res=collections.defaultdict(collections.Counter); nextturn=collections.defaultdict(collections.Counter)
for exp,cfgs in (("e08-st",("check","repl","full")),("e08b-st-auto",("auto","auto-repl"))):
    for cfg in cfgs:
        for f in glob.glob(f"{repo.ROOT}/results/{exp}/{cfg}/*/r*/trace.jsonl"):
            evs=[json.loads(l) for l in open(f) if l.strip()]
            tools=[e for e in evs if e.get('type')=='tool']
            for i,e in enumerate(tools):
                if e.get('name') not in ('edit','write'): continue
                r=str(e.get('result') or '')
                if not r.startswith('Successfully'): continue
                p=(e.get('args') or {}).get('path') or ''
                if not p.endswith(('.clj','.cljc','.edn')): continue
                base=os.path.basename(p)
                key='repaired' if 'Unbalanced delimiters were fixed automatically' in r else 'not repaired'
                nxt='none'; nt='other'
                for e2 in tools[i+1:]:
                    c=classify(e2,base,p)
                    if c:
                        nxt=c
                        break
                # within the next turn only
                for e2 in tools[i+1:]:
                    if e2.get('turn')==e.get('turn'): continue
                    if e2.get('turn')!=e.get('turn')+1: break
                    c=classify(e2,base,p)
                    if c: nt=c; break
                res[key][nxt]+=1; nextturn[key][nt]+=1
for key in ('repaired','not repaired'):
    n=sum(res[key].values())
    print(f"{key:13} n={n:4d}  next action on the same file: " + ", ".join(f"{k} {v} ({100*v/n:.0f}%)" for k,v in res[key].most_common()))
    n2=sum(nextturn[key].values())
    print(f"{'':13}           in the very next turn:          " + ", ".join(f"{k} {v} ({100*v/n2:.0f}%)" for k,v in nextturn[key].most_common()))
