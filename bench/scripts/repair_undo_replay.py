#!/usr/bin/env python3
"""Which automatic repairs exactly undo the edit that triggered them? (offline, from traces)

    python3 scripts/repair_undo_replay.py EXP …

For every repair that followed an exact-text edit: the file as the edit left it (`pre-text` in the
trace), the file after the repair (the lines printed in the repair note put into it) and the file
before the edit (new text replaced by old text). A repair "undoes the edit" when the last two are
identical: the model changed nothing but delimiters and the repair put them back. No model calls.
"""
import glob, json, re, sys
import repo
NOTE_LINE = re.compile(r"^\s*(\d+)\| ?(.*)$")
def repaired_lines(result):
    out=[]; grab=False
    for line in (result or "").splitlines():
        if "now read" in line: grab=True; continue
        if grab:
            m=NOTE_LINE.match(line)
            if m: out.append((int(m.group(1)), m.group(2)))
            elif line.strip(): grab=False
    return out
tot=0; edits=0; undo=[]; unknown=0
for exp in sys.argv[1:]:
    for f in sorted(glob.glob(f'{repo.ROOT}/results/{exp}/*/*/r*/trace.jsonl')):
        cfg,task,rep=f.split('/')[-4:-1]
        for l in open(f):
            if not l.strip(): continue
            e=json.loads(l)
            if e.get('type')!='tool': continue
            m=e.get('meta') or {}
            st=m.get('check-status')
            sts=st if isinstance(st,list) else [st]
            if 'repaired' not in [str(x) for x in sts]: continue
            tot+=1
            if e['name']!='edit': continue
            edits+=1
            a=e.get('args') or {}
            old=a.get('oldText'); new=a.get('newText')
            det=[d for d in (m.get('check-detail') or []) if d.get('status')=='repaired']
            if not det or old is None or new is None or 'pre-text' not in det[0]: unknown+=1; continue
            post=det[0]['pre-text']
            lines=post.split('\n')
            shown=repaired_lines(str(e.get('result')))
            if not shown or '(and ' in str(e.get('result')) and 'more lines)' in str(e.get('result')): unknown+=1; continue
            for n,t in shown:
                if 1<=n<=len(lines): lines[n-1]=t
            repaired='\n'.join(lines)
            # every position of newText in post
            i=post.find(new); hit=False
            while i!=-1:
                before=post[:i]+old+post[i+len(new):]
                if before==repaired: hit=True; break
                i=post.find(new,i+1)
            if hit: undo.append((exp,cfg,task,rep,e['turn'],len(old),len(new)))
print(f'repairs {tot}; after edit {edits}; not reconstructible {unknown}; exact undo of the edit: {len(undo)}')
for u in undo: print('  ',*u)
