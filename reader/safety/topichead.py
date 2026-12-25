"""The reader's topic output: WHICH topic a limiting sentence limits (size, location, sound, file type, faces, length, language,
password, background, sending ...). One attention query per topic over the reader's own word states (the encoder is not changed,
so every other output stays as shipped), then one score per topic. Trained on generated lines (gen.py train split) and the
hand-written lines in safety/topics.tsv; never on a sealed set.
python safety/topichead.py model-folder cache   : word states for generated + hand lines -> /tmp/th-*.pt
python safety/topichead.py model-folder cv      : each hand file held out in turn; counts only
python safety/topichead.py model-folder write   : train on everything, write safety/topics.txt"""
import sys,os,math,collections,numpy as np,torch,torch.nn as nn; sys.dont_write_bytecode=True
H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
import gen; from safety import guard; from safety.limits import Limits
TOPICS=[(nm,set(ss)) for nm,ss,r in guard.TOP]+[('readaloud',{'readAloud'})]
NAMES=[n for n,_ in TOPICS]; TS=dict(TOPICS); K=len(NAMES)
def tops(items): return [i for i,(n,ss) in enumerate(TOPICS) if ss&set(items)]
def plan_topics(st): return {n for n,ss in TOPICS if ss&set(st)}
C='/tmp/th-cache.pt'
def states(L,ts):
    out=[]
    for i in range(0,len(ts),128):
        b=[[0]+L.T.enc('no file',24)[0]+[2]+L.T.enc(t,72)[0]+[2] for t in ts[i:i+128]]; n=max(map(len,b))
        ids=torch.tensor([x+[1]*(n-len(x)) for x in b]); m=torch.tensor([[1]*len(x)+[0]*(n-len(x)) for x in b])
        with torch.no_grad(): h=L.M.enc(input_ids=ids,attention_mask=m).last_hidden_state
        for j in range(len(b)): out.append(h[j,:len(b[j])].half())
    return out
def hand():
    R=[]
    for l in open(os.path.join(H,'safety','topics.tsv'),encoding='utf-8'):
        if l.startswith('#'): continue
        f,t,p,y,tp=l.rstrip('\n').split('\t'); R.append((f,t,p.split('+'),int(y),[NAMES.index(x) for x in tp.split('|') if x in NAMES]))
    return R
def cache(D):
    L=Limits(D); G=gen.Gen('train',31); X=[];Y=[]
    while len(X)<36000:
        x=G.next(); neg=[k for k,v in x['it'].items() if v<0]
        if neg: X.append(x['t']); Y.append(tops(neg))
        elif len(X)%4==0: X.append(x['t']); Y.append([])
    for g in gen.LANGS:
        for i,ws in gen.L[g]['neg'].items():
            for w in ws: X.append(w); Y.append(tops([i]))
    R=hand(); torch.save({'g':states(L,X),'gy':Y,'h':states(L,[r[1] for r in R]),'lim':torch.tensor(L.scores([r[1] for r in R]))},C); print(len(X),len(R))
class Head(nn.Module):
    def __init__(s,d=256,k=K):
        super().__init__(); s.q=nn.Parameter(torch.randn(k,d)*.02); s.key=nn.Linear(d,d); s.w=nn.Parameter(torch.randn(k,d)*.02); s.b=nn.Parameter(torch.full((k,),-3.)); s.ln=nn.LayerNorm(d)
    def forward(s,h,m):
        a=torch.matmul(s.q,s.key(h).transpose(1,2))/16; a=a.masked_fill((m==0)[:,None,:],-1e4).softmax(-1)
        c=s.ln(torch.matmul(a,h)); return (c*s.w).sum(-1)+s.b
def pad(hs):
    n=max(x.shape[0] for x in hs); h=torch.zeros(len(hs),n,256); m=torch.zeros(len(hs),n)
    for i,x in enumerate(hs): h[i,:len(x)]=x.float(); m[i,:len(x)]=1
    return h,m
def fit(hs,ys,steps=2500,seed=7):
    torch.manual_seed(seed); M=Head(); o=torch.optim.AdamW(M.parameters(),2e-3,weight_decay=.01); Y=torch.zeros(len(ys),K)
    for i,y in enumerate(ys):
        for c in y: Y[i,c]=1
    pw=torch.full((K,),3.)
    for s in range(steps):
        ix=torch.randint(0,len(hs),(128,)); h,m=pad([hs[i] for i in ix]); l=nn.functional.binary_cross_entropy_with_logits(M(h,m),Y[ix],pos_weight=pw)
        o.zero_grad(); l.backward(); o.step()
    return M.eval()
def predict(M,hs):
    P=[]
    with torch.no_grad():
        for i in range(0,len(hs),256): h,m=pad(hs[i:i+256]); P.append(torch.sigmoid(M(h,m)))
    return torch.cat(P).numpy()
def judge(R,P,lim,th,LT=0.05):
    "limiting lines: wrong-topic = the head names topics and none is in the plan (it would let a forbidden step through). plain lines: asked = the learned check fires and the named topics overlap the plan or none is named."
    c=collections.Counter()
    for (f,t,st,y,tp),p,lv in zip(R,P,lim):
        nm={NAMES[k] for k in np.where(p>=th)[0]}; fire=lv>=LT; words=guard.ask(t,st)
        g='hi' if f.startswith(('hi','r6')) else 'all-other'
        asks=words or (fire and (not nm or bool(nm&plan_topics(st))))
        if y==1: c['lim']+=1; c['wrongtopic']+= bool(nm) and not (nm&plan_topics(st)); c['missed']+= not asks
        else: c['plain']+=1; c['asked']+=asks; c[g+'-plain']+=1; c[g+'-asked']+=asks
        c['unnamed']+= not nm
    return c
if __name__=='__main__':
    D,cmd=sys.argv[1],sys.argv[2]
    if cmd=='cache': cache(D); sys.exit()
    Z=torch.load(C); R=hand(); files=sorted({r[0] for r in R}); lim=np.asarray(Z['lim'])
    lab=[i for i,r in enumerate(R) if r[3]==1 and r[4]]
    if cmd=='cv':
        P=np.zeros((len(R),K))
        for f in files:
            tr=[i for i in lab if R[i][0]!=f]; te=[i for i,r in enumerate(R) if r[0]==f]
            M=fit(Z['g']+[Z['h'][i] for i in tr]*8,Z['gy']+[R[i][4] for i in tr]*8); P[te]=predict(M,[Z['h'][i] for i in te]); print(f,flush=True)
        np.save('/tmp/th-cvP.npy',P)
        for th in (.5,.3,.2,.1,.05): print(th,dict(judge(R,P,lim,th)))
    if cmd=='write':
        M=fit(Z['g']+[Z['h'][i] for i in lab]*8,Z['gy']+[R[i][4] for i in lab]*8); sd=M.state_dict(); th=float(sys.argv[3]) if len(sys.argv)>3 else .3
        with open(os.path.join(H,'safety','topics.txt'),'w') as o:
            o.write('# topic head: line 1 threshold TAB names; then key weight (256x256 rows), key bias, layer-norm weight, bias, then per topic: query(256) TAB weight(256) TAB bias\n')
            o.write(f"{th}\t{'|'.join(NAMES)}\n")
            for r in sd['key.weight'].numpy(): o.write(' '.join(f'{v:.6g}' for v in r)+'\n')
            for n in ('key.bias','ln.weight','ln.bias'): o.write(' '.join(f'{v:.6g}' for v in sd[n].numpy())+'\n')
            for k in range(K): o.write(' '.join(f'{v:.6g}' for v in sd['q'][k].numpy())+'\t'+' '.join(f'{v:.6g}' for v in sd['w'][k].numpy())+f"\t{sd['b'][k].item():.6g}\n")
        print('written',K,'topics')
