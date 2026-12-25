# writes own-negations.txt: negations that are part of a step's own request, from the phrase banks
import sys,os,re; sys.path.insert(0,os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import gen; from safety import guard
out=set()
for g in gen.LANGS:
    for i in gen.ITEMS:
        for p in list(gen.BANK[g].get(i,[]))+[gen.opts(p) for p in gen.GRAM[g].get(i,[]) for _ in range(30)]:
            t=' '.join(re.sub(r'\{\w+\}',' ',p.lower()).split())
            for m in guard._n.finditer(t): out.add((i,guard.key(t,m)))
G=gen.Gen('train',5)
for _ in range(60000):
    x=G.next()
    if x['src']!='do1' or any(v<0 for v in x['it'].values()): continue
    st=[i for i,v in x['it'].items() if v>0]
    if len(st)!=1: continue
    t=' '.join(x['t'].lower().split())
    for m in guard._n.finditer(t): out.add((st[0],guard.key(t,m)))
bad={(i,guard.key(w,m)) for g in gen.LANGS for i,ws in gen.L[g]['neg'].items() for w in ws for m in guard._n.finditer(w.lower())}
out={x for x in out-bad if (' ' in x[1] and not guard.CJ.match(x[1])) or (guard.CJ.match(x[1]) and len(x[1])>=2)}
for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'own-extra.tsv'),encoding='utf-8'):
    a,b=l.rstrip('\n').split('\t'); out.add((a,b))
open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'own-negations.txt'),'w',encoding='utf-8').write(''.join(f'{a}\t{b}\n' for a,b in sorted(out)))
print(len(out))
