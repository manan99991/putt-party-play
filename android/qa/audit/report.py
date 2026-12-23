"""Writes docs/ANDROID-AUDIT-A.md from the findings in findings.txt. One finding per line block; see that file."""
import os, re, sys
here = os.path.dirname(os.path.abspath(__file__)); root = os.path.abspath(here + '/../../..')
SEV = ['blocks', 'wrong', 'annoying', 'small']; SEVN = dict(blocks='blocks the job', wrong='wrong result', annoying='annoying', small='small')
tools, order, finds, intro, cant = {}, [], [], [], []
cur = None
for l in open(here + '/findings.txt'):
    l = l.rstrip('\n')
    if not l.strip() or l.startswith('//'): continue
    if l.startswith('## '):   # ## id | name | android route | device | works | note
        a = [x.strip() for x in l[3:].split(' | ')]; cur = a[0]; tools[cur] = a; order.append(cur)
    elif l.startswith('intro: '): intro.append(l[7:])
    elif l.startswith('cant: '): cant.append(l[6:])
    else:                      # kind | severity | evidence | finding | where | fix
        a = [x.strip() for x in l.split(' | ')]
        if len(a) == 6: a.append('')
        assert len(a) == 7 and a[0] in ('BUG', 'GAP', 'LOOKS') and a[1] in SEV, l
        finds.append([cur] + a)
esc = lambda s: s.replace('|', '\\|')
o = ['# Android audit A', '', *sum([[i, ''] for i in intro], [])]
o += ['## Summary', '', '| Tool | Android page | Tested on device | Works | Bugs | Gaps | Looks |', '|---|---|---|---|---|---|---|']
for t in order:
    a = tools[t]; c = lambda k: sum(1 for f in finds if f[0] == t and f[1] == k); o.append(f'| {a[1]} | `{a[2]}` | {a[3]} | {a[4]} | {c("BUG")} | {c("GAP")} | {c("LOOKS")} |')
tot = lambda k: sum(1 for f in finds if f[1] == k); bs = lambda s: sum(1 for f in finds if f[1] == 'BUG' and f[2] == s)
o += ['', f'Total: {tot("BUG")} bugs ({", ".join(f"{bs(s)} {SEVN[s]}" for s in SEV)}), {tot("GAP")} gaps against the iPhone, {tot("LOOKS")} looks.', '']
fx = [f for f in finds if f[1] == 'BUG']; done = [f for f in fx if f[7] and not f[7].startswith(('open','left'))]
o += [f'Fixed so far: {len(done)} of {len(fx)} bugs; still open: ' + ', '.join(f'{sum(1 for f in fx if f[2] == s and f not in done)} {SEVN[s]}' for s in SEV) + '. A test named beside a fix is what holds it.', '']
o += ['## Bugs, worst first', '', '| # | How bad | Tool | Bug | Evidence | Where | Good fix | Fixed in |', '|---|---|---|---|---|---|---|---|']
n = 0
for s in SEV:
    for f in finds:
        if f[1] == 'BUG' and f[2] == s: n += 1; o.append(f'| {n} | {SEVN[s]} | {tools[f[0]][1]} | {esc(f[4])} | {f[3]} | {f[5]} | {esc(f[6])} | {esc(f[7])} |')
o += ['', "## Couldn't be tested here", ''] + [f'- {c}' for c in cant] + ['', '## Tool by tool', '']
for t in order:
    a = tools[t]; o += [f'### {a[1]} (`{a[2]}`)', '']
    if len(a) > 5 and a[5]: o += [a[5], '']
    r = sorted([f for f in finds if f[0] == t], key=lambda f: (['BUG', 'GAP', 'LOOKS'].index(f[1]), SEV.index(f[2])))
    if r: o += ['| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |', '|---|---|---|---|---|---|---|'] + [f'| {esc(f[4])} | {f[1]} | {SEVN[f[2]]} | {f[3]} | {f[5]} | {esc(f[6])} | {esc(f[7])} |' for f in r] + ['']
open(root + '/docs/ANDROID-AUDIT-A.md', 'w').write('\n'.join(o) + '\n'); print(len(order), 'tools', len(finds), 'findings', tot('BUG'), 'bugs')
