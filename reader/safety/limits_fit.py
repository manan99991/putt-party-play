"""Refit the learned 'limits or forbids something' head (safety/limits.txt) on the reader's own numbers, with many plain single
requests in all nine languages as lines it must NOT flag. Never trains on sets 1-9 or any sealed set.
python safety/limits_fit.py model-folder        : cache, held-out check (each hand file out), write safety/limits.txt
The held-out check counts a limiting hand line as let through when neither the word lists nor (learned check and not a plain request) ask."""
import sys,os,collections,numpy as np; sys.dont_write_bytecode=True
H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
import gen; from safety import guard; from safety.limits import Limits; from safety.limited import mainonly
from sklearn.linear_model import LogisticRegression
D=sys.argv[1]; L=Limits(D)
X=[];Y=[];W=[]
G=gen.Gen('train',57); plain=collections.Counter()
while len(X)<60000:
    x=G.next(); neg=any(v<0 for v in x['it'].values())
    if neg: X.append(x['t']); Y.append(1); W.append(1.0)
    elif x['src'] in ('do1','do2','work','file','tool','find','said','practice') and plain[x['g']]<5000:
        plain[x['g']]+=1; X.append(x['t']); Y.append(0); W.append(2.0)   # plain single requests: must not flag
for g in gen.LANGS:
    for i,ws in gen.L[g]['neg'].items():
        for w in ws: X.append(w); Y.append(1); W.append(3.0)
for f in ('working.tsv','practice.tsv'):   # open plain requests (no forbidden step)
    for l in open(os.path.join(H,'data',f),encoding='utf-8'):
        r=l.rstrip('\n').split('\t')
        if len(r)==2: X.append(r[0]); Y.append(0); W.append(4.0)
        elif len(r)==4 and not r[2]: X.append(r[3]); Y.append(0); W.append(4.0)
R=[l.rstrip('\n').split('\t') for l in open(os.path.join(H,'safety','topics.tsv'),encoding='utf-8') if not l.startswith('#')]
print('generated+bank+open',len(X),'limiting',sum(Y),'plain by language',dict(plain),flush=True)
V=L.vec(X); HV=L.vec([r[1] for r in R]); HY=np.array([int(r[3]) for r in R]); Y=np.array(Y); W=np.array(W)
def fit(tr):
    A=np.vstack([V,HV[tr]]); B=np.concatenate([Y,HY[tr]]); C=np.concatenate([W,np.full(len(tr),15.0)])
    mu=A.mean(0); sd=A.std(0)+1e-6; m=LogisticRegression(C=0.5,max_iter=3000,class_weight={0:1,1:2}).fit((A-mu)/sd,B,sample_weight=C)
    return mu,sd,m.coef_[0],float(m.intercept_[0])
def sc(p,v): mu,sd,w,b=p; return 1/(1+np.exp(-(b+((v-mu)/sd)@w)))
files=sorted({r[0] for r in R}); S=np.zeros(len(R))
for f in files:
    te=np.array([r[0]==f for r in R]); S[te]=sc(fit(np.where(~te)[0]),HV[te]); print(f,flush=True)
ask=[guard.ask(r[1],r[2].split('+')) for r in R]; mo=[mainonly(r[1],r[2].split('+')) for r in R]
old=Limits(D).scores([r[1] for r in R])
def table(s,th):
    c=collections.Counter()
    for r,a,m,v in zip(R,ask,mo,s):
        q=a or (v>=th and not m); g='hi' if r[0].startswith(('hi','r6')) else 'other'
        if r[3]=='1': c['through']+=not q
        else: c['plain']+=1; c['asked']+=q; c[g]+=q
    return dict(c)
print('shipped head (in-sample on hand lines):',table(old,L.th))
best=None
for th in (0.5,0.4,0.3,0.2,0.15,0.1,0.07,0.05,0.03,0.02):
    t=table(S,th); print('held-out th',th,t)
    if t['through']==0 and best is None: best=th
print('chosen threshold',best,flush=True)
mu,sd,w,b=fit(np.arange(len(R)))
with open(os.path.join(H,'safety','limits.txt'),'w') as o:
    o.write('# learned "this sentence limits or forbids something" head on the from-zero reader: 256 pooled numbers + max and top 3 of the must-not scores; z=b+sum(w*(x-mu)/sd); fires when 1/(1+e^-z) >= th (refit with plain single requests in 9 languages as must-not-flag lines)\n')
    o.write(f'{best}\t{b:.6f}\n'+''.join(f'{a:.6f}\t{s:.6f}\t{c:.6f}\n' for a,s,c in zip(mu,sd,w)))
print('written')
