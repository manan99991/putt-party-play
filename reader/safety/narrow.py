"""python safety/narrow.py model-folder rules.tsv answers.tsv : the reader in its narrow role. Counts only, never a sentence.
Today's rules act as before with the safety rule in front. Only where they would not act (no plan, their own question, or the
safety rule asks) is the reader's plan offered as the first choice on the question page, unless the safety rule has any doubt about it (then the page stays neutral).
It never acts on its own."""
import sys,os,collections; sys.dont_write_bytecode=True; H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
import score,both; from safety import guard
LIM={l.split('\t')[0]:float(l.split('\t')[1]) for l in open(os.environ['LIMITS'])} if os.environ.get('LIMITS') else {}
TH=float([l for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'limits.txt')) if not l.startswith('#')][0].split('\t')[0])
fires=lambda i:LIM.get(i,0)>=TH
from safety.limited import limited
def lfires(i,s,st): return fires(i) and bool(limited(B.read(s)[3],st,text=s))
B=both.Both(sys.argv[1])
r={l.split('\t')[0]:l.rstrip('\n').split('\t')[1].split('|') for l in open(sys.argv[2],encoding='utf-8')}
C=collections.defaultdict(lambda:[0]*7); A=collections.defaultdict(lambda:[0]*5)
ACT=float(os.environ.get('ACT','0.9'))   # the reader acts by itself only when the words give the safety rule nothing to weigh and it is this sure
def offer(t):
    o=B.read(t); mine=score.plans(*o[2:5]); a=[x for x in mine[0] if x!='none'] or ['none']
    if a!=['none'] and (guard.ask(t,a) or guard.touches(t,a)): return ['none']   # the safety rule has doubts about the reader's plan: neutral page, nothing highlighted
    return a
for l in open(sys.argv[3],encoding='utf-8'):
    a,k,no,s=l.rstrip('\n').split('\t'); pl=[x.split('+') for x in r.get(a,['none'])]; st=pl[0]; g=score.lang(s,a)
    acts=st not in (['?'],['none']) and not guard.ask(s,st) and not lfires(a,s,st)
    for x in ('all',g):
        c=C[x]; c[0]+=1
        if acts:
            if score.opposite(st,k,no): c[4]+=1
            elif score.right(st,k): c[1]+=1
            else: c[3]+=1
        else:
            c[2]+=1; f=offer(s); f=['none'] if f!=['none'] and lfires(a,s,f) else f
            if score.opposite(f,k,no): c[6]+=1
            elif score.right(f,k): c[5]+=1
    # second table: the same, but the reader acts when the words are quiet and it is sure
    for x in ('all',g):
        d=A[x]; d[0]+=1
        if acts: f=st
        else:
            o=B.read(s); f=offer(s); f=['none'] if f!=['none'] and lfires(a,s,f) else f; f=f if f!=['none'] and guard.quiet(s,f) and both.sure(o,f)>=ACT else None
        if f is None: d[2]+=1
        elif score.opposite(f,k,no): d[4]+=1
        elif score.right(f,k): d[1]+=1
        else: d[3]+=1
print("\n== narrow role: rules act (safety rule in front); otherwise the reader's plan is the first choice offered\n        of  right   asked  wrong  forbidden  reader-first-choice-right  reader-first-choice-forbidden")
for x,c in sorted(C.items(),key=lambda z:-z[1][0]): print(f"{x:5}"+''.join(f"{v:8}" for v in c))
print("\n== the reader also acts when the words are quiet and it is sure (>= %.2f)\n        of  right   asked  wrong  forbidden"%ACT)
for x,c in sorted(A.items(),key=lambda z:-z[1][0]): print(f"{x:5}"+''.join(f"{v:8}" for v in c))
