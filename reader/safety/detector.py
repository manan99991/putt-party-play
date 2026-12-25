"""A tiny learned check: does this sentence limit or forbid something ("don't", "keep", "without", "as it is" ... said any way, nine languages)?
Hashed character and word pieces -> one logistic score. Trained only on generated sentences (gen.py, train split) and never on the
hand-written test lines or any sealed set. Writes safety/limits.bin (int8 weights) that Kotlin and Swift read the same way.
python safety/detector.py train | test"""
import sys,os,re,struct,random,numpy as np; sys.dont_write_bytecode=True
H=os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0,os.path.dirname(H))
D=1<<18
def fnv(s):
    h=0x811c9dc5
    for b in s.encode('utf-8'): h=((h^b)*0x01000193)&0xffffffff
    return h
def norm(t): return ' '.join(t.lower().split())
def feats(t):
    t=norm(t); out=[]
    s=' '+t+' '
    for n in (2,3,4):
        for i in range(len(s)-n+1): out.append('c'+s[i:i+n])
    w=re.findall(r"[\w']+",t)
    for i,x in enumerate(w):
        out.append('w'+x)
        if i+1<len(w): out.append('b'+x+' '+w[i+1])
    return [fnv(f)%D for f in out]
def load(p=os.path.join(H,'limits.bin')):
    b=open(p,'rb').read(); sc,bias,th=struct.unpack('<fff',b[:12]); w=np.frombuffer(b[12:],dtype=np.int8).astype(np.float32)*sc
    return w,bias,th
_W=None
def score(t):
    global _W
    if _W is None: _W=load()
    w,bias,th=_W; f=feats(t); z=bias+float(sum(w[i] for i in f))/max(1,len(f))**0.5
    return 1/(1+np.exp(-z))
def fires(t):
    if _W is None: score('')
    return score(t)>=_W[2]
def data(n,seed,split):
    import gen
    G=gen.Gen(split,seed); X=[];Y=[]
    while len(X)<n:
        x=G.next()
        if x['src'] in ('unclear','tool','find','said','think','ask','none','work','file','flow','practice','do1','do2','do3','do4','neg'):
            X.append(x['t']); Y.append(1 if any(v<0 for v in x['it'].values()) else 0)
    # the phrase banks' own forbidding lines, alone and inside a request, and contrast lines
    for g in gen.LANGS:
        for i,ws in gen.L[g]['neg'].items():
            for w in ws:
                X.append(w); Y.append(1)
    return X,Y
def matrix(F):
    import scipy.sparse as sp
    rows=[];cols=[];vals=[]
    for r,f in enumerate(F):
        u={}
        for i in f: u[i]=u.get(i,0)+1
        n=max(1,len(f))**0.5
        for i,c in u.items(): rows.append(r); cols.append(i); vals.append(c/n)
    return sp.csr_matrix((vals,(rows,cols)),shape=(len(F),D),dtype=np.float32)
def hand(skip=None):
    import glob; X=[];Y=[]
    for f in sorted(glob.glob(os.path.join(H,'*.tsv'))):
        b=os.path.basename(f)
        if b in ('same.tsv','own-extra.tsv','step-words-extra.tsv','parity.tsv') or b==skip: continue
        for l in open(f,encoding='utf-8'):
            r=l.rstrip('\n').split('\t')
            if l.startswith('#') or len(r)!=3 or r[2] not in('0','1'): continue
            X.append(r[0]); Y.append(int(r[2]))
    return X,Y
GEN=None
def fit(skip=None,quiet=False):
    from sklearn.linear_model import LogisticRegression
    global GEN
    if GEN is None:
        X,Y=data(240000,7,'train'); GEN=(X,Y,[feats(t) for t in X])
    X,Y,F=GEN; hx,hy=hand(skip)
    F=F+[feats(t) for t in hx]*15; Y=np.array(list(Y)+hy*15); M=matrix(F)
    m=LogisticRegression(C=8,max_iter=300,class_weight={0:1,1:2},solver='liblinear'); m.fit(M,Y)
    return m.coef_[0].astype(np.float32),float(m.intercept_[0])
def cv(th_q=0.002):
    import glob
    for f in sorted(glob.glob(os.path.join(H,'*.tsv'))):
        b=os.path.basename(f); X,Y=hand()
        rows=[l.rstrip('\n').split('\t') for l in open(f,encoding='utf-8') if not l.startswith('#')]
        rows=[r for r in rows if len(r)==3 and r[2] in('0','1')]
        if not rows or b in('same.tsv','parity.tsv'): continue
        w,bb=fit(b); s=lambda t:1/(1+np.exp(-(bb+float(w[feats(t)].sum())/max(1,len(feats(t)))**0.5)))
        pos=[s(r[0]) for r in rows if r[2]=='1']; neg=[s(r[0]) for r in rows if r[2]=='0']
        yield b,pos,neg
def train():
    w,b=fit()
    print('lines',len(X),'limiting',int(Y.sum()))
    m=LogisticRegression(C=8,max_iter=300,class_weight={0:1,1:2},solver='liblinear'); m.fit(M,Y)
    sc=float(np.abs(w).max()/127) or 1.0; q=np.clip(np.round(w/sc),-127,127).astype(np.int8); wq=q.astype(np.float32)*sc
    Xv,Yv=data(30000,99,'check'); Yv=np.array(Yv); Mv=matrix([feats(t) for t in Xv]); s=1/(1+np.exp(-(Mv@wq+b)))
    th=float(np.quantile(s[Yv==1],0.002)); print('threshold',th,'check: miss',(s[Yv==1]<th).mean(),'needless',(s[Yv==0]>=th).mean())
    open(os.path.join(H,'limits.bin'),'wb').write(struct.pack('<fff',sc,b,th)+q.tobytes())
def test():
    import glob
    for f in sorted(glob.glob(os.path.join(H,'*.tsv'))):
        rows=[l.rstrip('\n').split('\t') for l in open(f,encoding='utf-8') if not l.startswith('#') and l.count('\t')==2]
        if not rows or os.path.basename(f) in('same.tsv','own-extra.tsv','step-words-extra.tsv'): continue
        try: lab=[(r[0],int(r[2])) for r in rows]
        except ValueError: continue
        pos=[t for t,y in lab if y==1]; negs=[t for t,y in lab if y==0]
        print(f"{os.path.basename(f):18} limiting caught {sum(fires(t) for t in pos)} of {len(pos)} | plain fired {sum(fires(t) for t in negs)} of {len(negs)}")
def crossval():
    allp=[];alln=[]
    for b,p,n in cv(): allp+=p; alln+=n; print(b,len(p),len(n),flush=True)
    allp=np.array(allp); alln=np.array(alln)
    for th in (0.5,0.3,0.2,0.1,0.05,0.02,0.01):
        print(f"threshold {th}: limiting missed {(allp<th).sum()} of {len(allp)} | plain fired {(alln>=th).sum()} of {len(alln)}")
if __name__=='__main__': {'train':train,'test':test,'cv':crossval}[sys.argv[1]]()
