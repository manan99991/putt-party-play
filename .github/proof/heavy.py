"""The app's own functions that held the main thread longest in a `sample` file, and what they were waiting on."""
import re, sys
try: t = open(sys.argv[1], errors='ignore').read()
except OSError: print('no sample'); sys.exit()
m = re.search(r'\n(\s*\d+ Thread_\d+[^\n]*(?:com\.apple\.main-thread|Main Thread).*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)', t, re.S)
if not m: print('no main thread; the file starts:', ' / '.join((t[t.find('Call graph'):] if 'Call graph' in t else t[-1500:]).split('\n')[:14])[:1700], '| length', len(t)); sys.exit()
rows = []
for l in m.group(1).split('\n'):
    k = re.match(r'^([\s+!:|]*)(\d+) (.*)$', l)
    if k: rows.append((len(k.group(1)), int(k.group(2)), re.sub(r'\s+\[0x.*', '', k.group(3))))
total = rows[0][1]; print(f'main thread seen {total} times (every 2 ms)')
best = {}
for d, n, s in rows[1:]:
    if '(in HandyTools' in s: best[s] = max(best.get(s, 0), n)
for s, n in sorted(best.items(), key=lambda x: -x[1])[:45]: print(f'{n * 2:5d} ms  {s[:190]}')
leaf = {}
for i, (d, n, s) in enumerate(rows):
    kids = 0; j = i + 1; first = None
    while j < len(rows) and rows[j][0] > d:
        if first is None: first = rows[j][0]
        if rows[j][0] == first: kids += rows[j][1]
        j += 1
    if n > kids: leaf[s] = leaf.get(s, 0) + n - kids
for s, n in sorted(leaf.items(), key=lambda x: -x[1])[:22]: print(f'  at the bottom {n * 2:5d} ms  {s[:150]}')
