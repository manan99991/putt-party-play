import sys,numpy as np,collections; sys.dont_write_bytecode=True; sys.path.insert(0,'.')
import gen; from safety import guard
P=np.load(sys.argv[1]); full=P.shape[1]>20
TOPICS=[(nm,set(ss)) for nm,ss,r in guard.TOP]+[('readaloud',{'readAloud'})]
cov=set().union(*[ss for n,ss in TOPICS])
if P.shape[1]==21: TOPICS+=[('other',{x for x in gen.ITEMS if x not in cov and x!='none'})]
NAMES=[n for n,_ in TOPICS]; TS=dict(TOPICS); RX={nm:r for nm,ss,r in guard.TOP}
lim=[float(l.split('\t')[1]) for l in open('/tmp/hl-lim.tsv')]
R=[l.rstrip('\n').split('\t') for l in open('safety/topics.tsv',encoding='utf-8') if not l.startswith('#')]
def wtops(t):
    t=' '.join(t.lower().split()); return {nm for nm,r in RX.items() if r.search(t)}
show='-v' in sys.argv
for th in (.5,.3,.1,.05):
    c=collections.Counter()
    for (f,t,p,y,tp),pr,lv in zip(R,P,lim):
        st=p.split('+'); pt={n for n in NAMES if TS[n]&set(st)}
        head={NAMES[k] for k in np.where(pr>=th)[0]}; w=wtops(t)
        named=head&w if head and w else set()   # agree only
        words=guard.ask(t,st); fire=lv>=0.05
        asks=words or (fire and (not named or bool(named&pt)))
        g='hi' if f.startswith(('hi','r6')) else 'o'
        if y=='1':
            wt=bool(named) and not (named&pt); c['wrongtopic']+=wt; c['missed']+=not asks
            if wt and show and th==.3: print('WT',f,t,p,'head',sorted(head),'words',sorted(w))
        else: c['plain']+=1; c['asked']+=asks; c[g+'asked']+=asks; c[g+'plain']+=1
    print(th,dict(c))
c=collections.Counter(); th=.3
for (f,t,p,y,tp),pr,lv in zip(R,P,lim):
    if y!='0' or lv<0.05 or guard.ask(t,p.split('+')): continue
    st=p.split('+'); pt={n for n in NAMES if TS[n]&set(st)}; head={NAMES[k] for k in np.where(pr>=th)[0]}; w=wtops(t)
    k='headnone' if not head else ('wordnone' if not w else ('disagree' if not head&w else ('overlap' if head&w&pt else 'ok')))
    c[k]+=1
    if '-p' in sys.argv and k in('wordnone','disagree'): print(k,t,p,sorted(head),sorted(w))
print(dict(c))
