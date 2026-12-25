#!/usr/bin/env python3
"""Shares the full check's tests out over the Macs, by the time each took on the mini.
plan.py            what each group gets, and how long it takes on the mini
plan.py 3          group 3's runs, one line each: names for -only-testing, long tests alone
Every unit test class in the project is in exactly one group (a new class counts as 60 s); the screen tests are the full check's own plus those
in upgrade-tests.txt, and have a group to themselves, because they need an iPhone that nothing else has used."""
import glob, os, re, sys
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'); GROUPS = 5; RUN = 240     # seconds on the mini per run
known = dict((n, float(s)) for n, s in (l.split() for l in open(f'{root}/.github/split/timings.txt') if l.strip() and not l.startswith('#')))
def classes(target):
    found = set()
    for f in glob.glob(f'{root}/ios/{target}/**/*.swift', recursive=True):
        t = open(f, encoding='utf-8').read()
        for m in re.finditer(r'^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:final\s+|public\s+)*class\s+(\w+)\s*:\s*(\w+)', t, re.M):
            if m[2].endswith('TestCase') or m[2].endswith('Tests'): found.add(f'{target}/{m[1]}')
    return found
def tests(cls):
    """A long class is given test by test, so it can be shared out; its new tests come along."""
    target, name = cls.split('/')
    for f in glob.glob(f'{root}/ios/{target}/**/*.swift', recursive=True):
        t = open(f, encoding='utf-8').read(); i = re.search(rf'class\s+{name}\s*:', t)
        if i:
            body = t[i.end():]; j = re.search(r'^(?:@\w+\s+)*(?:final\s+)?class\s', body, re.M)
            return re.findall(r'func\s+(test\w+)\s*\(', body[:j.start()] if j else body)
    return []
long = {'/'.join(k.split('/')[:2]) for k in known if k.count('/') == 2}
def items(names):
    out = {}
    for n in names:
        if n in long:
            for t in tests(n): out[f'{n}/{t}'] = known.get(f'{n}/{t}', 60)
        else: out[n] = known.get(n, 60)
    return out
unit = items(classes('HandyToolsTests'))
screens = {f'HandyToolsUITests/{c}' for c in ('ToolSmokeTests', 'SendSheetTests', 'FreezeGateTests', 'NoInstantTimerTests')}
extra = [l.strip() for l in open(f'{root}/.github/upgrade-tests.txt') if l.strip().startswith('HandyToolsUITests/')] if os.path.exists(f'{root}/.github/upgrade-tests.txt') else []
ui = items(screens); ui.update({e: known.get(e, 60) for e in extra if '/'.join(e.split('/')[:2]) not in screens})
groups = [dict() for _ in range(GROUPS - 1)]
for n, s in sorted(unit.items(), key=lambda x: (-x[1], x[0])): min(groups, key=lambda g: (sum(g.values()), len(g)))[n] = s
groups.append(ui)
def runs(g):
    """Short runs, so a Mac that is lost or stuck takes only one of them with it."""
    out, now, spent = [], [], 0
    for n, s in sorted(g.items()):
        if now and spent + s > RUN: out.append(now); now, spent = [], 0
        now.append(n); spent += s
    return out + ([now] if now else [])
if len(sys.argv) > 1:
    for r in runs(groups[int(sys.argv[1]) - 1]): print(' '.join(r))
else:
    for i, g in enumerate(groups, 1): print(f'group {i}: {len(g)} names in {len(runs(g))} runs, {sum(g.values()) / 60:.0f} min on the mini')
    all_ = [n for g in groups for n in g]; assert len(all_) == len(set(all_)); print(len(all_), 'names, each once')
