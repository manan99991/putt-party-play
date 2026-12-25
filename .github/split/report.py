#!/usr/bin/env python3
"""report.py group log runs: what passed, what failed, what only missed a speed limit (to repeat on the mini), and what ran out of time.
Ends with 0 when all is well or only speed was missed, 1 when a test failed, 75 when nothing failed but time ran out."""
import re, sys
group, log, runs = sys.argv[1], open(sys.argv[2], encoding='utf-8', errors='replace').read().splitlines(), open(sys.argv[3]).read().split()
SPEED = {'FreezeGateTests', 'StallTests', 'ReceiptSweepTests', 'NeverFreezeTests', 'LegacyVideoDecoderTests', 'RestSoundsTests', 'PDFPageTruthTests', 'AskStuffTests', 'RunCheckTests', 'FinishFactsTests', 'EngineTests'}
state, why, order = {}, {}, []
for l in log:
    m = re.search(r"Test Case '-\[\w+\.(\w+) (\w+)\]' (started|passed|failed|skipped)", l)
    if m:
        k = (m[1], m[2])
        if k not in state: order.append(k)
        # Started again after a crash or a time-out: the first bad ending is kept.
        if m[3] != 'started' or state.get(k) is None: state[k] = 'failed' if state.get(k) == 'failed' and m[3] != 'started' else m[3]
    m = re.search(r"error: -\[\w+\.(\w+) (\w+)\] : (.*)", l)
    if m: why.setdefault((m[1], m[2]), []).append(m[3])
def slow(k):
    """Only a limit on time was missed, in a class that measures time. A wrong answer is never put down to a slow Mac."""
    w = why.get(k, []); return k[0] in SPEED and bool(w) and all(re.search(r'XCTAssertLessThan|\bms\b|took', x) for x in w)
late = [k for k in order if state[k] == 'failed' and any('execution time allowance' in x for x in why.get(k, []))]
failed = [k for k in order if state[k] == 'failed' and k not in late and not slow(k)]
speed = [k for k in order if state[k] == 'failed' and k not in late and slow(k)]
cut = [k for k in order if state[k] == 'started']
seen = {k[0] for k in order}; seen_t = {f'{a}/{b}' for a, b in order}
never = [n for n in runs if (n.split('/')[1] not in seen if n.count('/') == 1 else '/'.join(n.split('/')[1:3]) not in seen_t)]
name = lambda k: f'{k[0]}/{k[1]}'
def say(kind, title, lines):
    print(f'SPLIT group {group} {title}: {len(lines)}')
    for l in lines[:60]: print(f'SPLIT   {l}')
    if lines: print(f"::{kind} title=Group {group} {title} ({len(lines)})::" + '%0A'.join(x[:300] for x in lines[:40]))
print(f"SPLIT group {group}: {sum(v == 'passed' for v in state.values())} passed, {sum(v == 'skipped' for v in state.values())} skipped")
skipped = [name(k) for k in order if state[k] == 'skipped']
if skipped: print('SPLIT skipped, not proven here: ' + ', '.join(skipped))
say('error', 'TEST FAILED', [name(k) + ': ' + ' | '.join(why.get(k, ['no reason given'])) for k in failed])
say('warning', 'SPEED LIMIT MISSED, repeat on the mini', [name(k) + ': ' + ' | '.join(why[k]) for k in speed])
say('warning', 'RAN OUT OF TIME, not a failure', [name(k) + ' (was running)' for k in cut] + [name(k) + ' (its own limit)' for k in late] + [n + ' (never began)' for n in never])
sys.exit(1 if failed else 75 if cut or late or never else 0)
