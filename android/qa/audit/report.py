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
# What stands behind each fix. A bug is "tested" only when something that ran would fail if it came back.
SW='SweepOnDeviceTest'; JK='JobsKeepOnDeviceTest'
PROOF = {'Mood Diary': SW, 'The words beside a switch': SW, 'The "Have a look first" preview': SW, 'Photos can only be chosen one at a time, on every tab': SW, 'Leave the page after a photo is done': JK,
 'Leave after a result and come back: video': JK, 'One video at a time.': SW, 'One file at a time.': SW, 'One photo at a time.': SW, 'Only one file can be sent at a time': SW, 'The first tab, Capture, takes one photo': SW, 'One receipt at a time.': SW,
 'One photo at a time: four receipts': 'SeveralFilesOnDeviceTest', 'Leave and come back: all pages are gone': SW, '"Page removed" with no way': SW, 'Leave and come back: the photos are gone': JK, 'Only one PDF can be added': SW, '"My cards have a back side" is cut': SW,
 'A long clip: "it couldn\'t be looked through"': 'ScrubLongOnDeviceTest', 'Checked all 46 photos and 0 videos': 'VideosRefusedOnDeviceTest', '"Checked all 46 photos and 0 videos': 'VideosRefusedOnDeviceTest', 'The date read off the receipt can\'t be changed': 'OneReaderOnDeviceTest (no day read; changing a day that was read is read only)',
 '05/12/2026 on a rupee': 'ReceiptWordsTest', 'A German receipt read perfectly': 'ReceiptWordsTest, OneReaderOnDeviceTest'}
# 24 Dec: the ones that had only been read, now each with a test of its own (branch tenzy-android-fix-a-tests).
F='LeftoversPhotosOnDeviceTest'
PROOF.update({'The photo is opened on the main thread': F, "Each result's picture is opened on the main thread": F})
G='LeftoversPagesOnDeviceTest'; V='LeftoversVideosOnDeviceTest'; D='LeavingAndDamagedOnDeviceTest'
PROOF.update({'The switch "Strip location': F, 'On the shared-file page, tapping': F, "That page doesn't show what was shared": F+', '+D, 'On that page the lines under the names': F, 'At the largest text size': F, 'Result size and "Done"': F, 'Scrolling with a finger on the photo': F,
 'After choosing photos the page stays': F, 'The main button is cut at normal': F, 'With several photos, "Save"': F, '"See them all" is see-through': G, '"Send another way': F, "Quick Sort's title": F, 'It says "694.7 MB': F, '"Review" on Large videos': F,
 'Back loses every box': G, '"Start again" on the finished page': G+', '+D, 'Leaving loses the new order': G, 'It opens with a CONFIDENTIAL': G, "A photo that can't be opened does nothing": F, "The keyboard's tick": G, 'Back from a receipt leaves': G+', '+D,
 'The plan is gone once': G, "After choosing a video the page doesn't show it": V, 'One video at a time, and after it fails': V+', '+D, "The finished video can't be saved": V, "The finished reel can't be saved": V, 'After "Make my reel"': V, "The finished trailer can't be saved": V,
 'Progress and Stop are under': V, 'A ready-made job gives its result the name': F, 'A damaged photo opens as an empty': F, "The finished GIF can't be watched": F, 'The size box cuts': F, 'A damaged photo in a pair': F, "A photo that can't be opened is dropped": F, '"Style" is shown for a video': F,
 'The result lands below the fold': V, 'A damaged photo is called "Sky': F, 'Share & Connect tells Android': F, '"The older ones are already selected"': F, '"Save as Excel" and "Save CSV"': G, '"Save to my files" never says': G, 'After Save nothing says it saved': G, 'While it works there is a thin line': V})
# What a phone can't show here, and why.
CANT = {'"Remove bg" and "Passport" need a part': "can't be tested: the emulator has no Google Play to fetch the part from; the words for each ending are tested with a stand-in (CutoutOnDeviceTest)",

 "The test notice isn't marked": "not in the app any more: Medicine Reminders is left out of the store build"}
FOUND = {"The finished GIF can't be watched": 'was still there; repaired 24 Dec', 'Back from a receipt leaves': 'an unsaved receipt was still lost; repaired 24 Dec', "That page doesn't show what was shared": 'a damaged photo was still not said; repaired 24 Dec', '"Start again" on the finished page': 'Organize Pages was missed; repaired 24 Dec', 'One video at a time, and after it fails': 'a damaged one could wait for ever; repaired 24 Dec', 'While it works there is a thin line': 'the time left climbed; repaired 24 Dec'}
READ = ()   # a test is named, but it doesn't look at this
HAND = ('A full phone:',)                             # tried by a tester by hand, no test holds it
def proof(f):
    t = f[4]
    for k, v in CANT.items():
        if t.startswith(k): return v
    if t.startswith(HAND): return 'tested by hand'
    for k, v in PROOF.items():
        if t.startswith(k): return 'tested · ' + v + next((' · FAULT FOUND: ' + x for q, x in FOUND.items() if t.startswith(q)), '')
    m = re.findall(r'\b\w+Test\b', re.sub(r'failed on 1\.0\.24.*', '', f[7])); return 'tested · ' + ', '.join(dict.fromkeys(m)) if m else 'read only'
esc = lambda s: s.replace('|', '\\|')
o = ['# Android audit A', '', *sum([[i, ''] for i in intro], [])]
o += ['## Summary', '', '| Tool | Android page | Tested on device | Works | Bugs | Gaps | Looks |', '|---|---|---|---|---|---|---|']
for t in order:
    a = tools[t]; c = lambda k: sum(1 for f in finds if f[0] == t and f[1] == k); o.append(f'| {a[1]} | `{a[2]}` | {a[3]} | {a[4]} | {c("BUG")} | {c("GAP")} | {c("LOOKS")} |')
tot = lambda k: sum(1 for f in finds if f[1] == k); bs = lambda s: sum(1 for f in finds if f[1] == 'BUG' and f[2] == s)
o += ['', f'Total: {tot("BUG")} bugs ({", ".join(f"{bs(s)} {SEVN[s]}" for s in SEV)}), {tot("GAP")} gaps against the iPhone, {tot("LOOKS")} looks.', '']
fx = [f for f in finds if f[1] == 'BUG']; done = [f for f in fx if f[7] and not f[7].startswith(('open','left'))]
o += [f'Fixed so far: {len(done)} of {len(fx)} bugs; still open: ' + ', '.join(f'{sum(1 for f in fx if f[2] == s and f not in done)} {SEVN[s]}' for s in SEV) + '. ', f'Of the {len(fx)}: {sum(proof(f).startswith("tested ·") for f in fx)} tested (something that ran would fail if the bug came back), {sum(proof(f) == "tested by hand" for f in fx)} tested by hand, {sum(proof(f).startswith("read only") for f in fx)} read only, {sum(proof(f).startswith("can") for f in fx)} can't be tested on an emulator, {sum(proof(f).startswith("not in") for f in fx)} about a tool no longer in the app. The tests found {sum("FAULT FOUND" in proof(f) for f in fx)} still there after they had been called fixed; those are repaired on 24 Dec.', '']
o += ['## Bugs, worst first', '', '| # | Fix | How bad | Tool | Bug | Evidence | Where | Good fix | Fixed in |', '|---|---|---|---|---|---|---|---|---|']
n = 0
for s in SEV:
    for f in finds:
        if f[1] == 'BUG' and f[2] == s: n += 1; o.append(f'| {n} | {proof(f)} | {SEVN[s]} | {tools[f[0]][1]} | {esc(f[4])} | {f[3]} | {f[5]} | {esc(f[6])} | {esc(f[7])} |')
o += ['', "## Couldn't be tested here", ''] + [f'- {c}' for c in cant] + ['', '## Tool by tool', '']
for t in order:
    a = tools[t]; o += [f'### {a[1]} (`{a[2]}`)', '']
    if len(a) > 5 and a[5]: o += [a[5], '']
    r = sorted([f for f in finds if f[0] == t], key=lambda f: (['BUG', 'GAP', 'LOOKS'].index(f[1]), SEV.index(f[2])))
    if r: o += ['| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in | Fix |', '|---|---|---|---|---|---|---|---|'] + [f'| {esc(f[4])} | {f[1]} | {SEVN[f[2]]} | {f[3]} | {f[5]} | {esc(f[6])} | {esc(f[7])} | {proof(f) if f[1] == "BUG" else ""} |' for f in r] + ['']
open(root + '/docs/ANDROID-AUDIT-A.md', 'w').write('\n'.join(o) + '\n'); print(len(order), 'tools', len(finds), 'findings', tot('BUG'), 'bugs')
