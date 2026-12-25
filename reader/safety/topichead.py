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
_cov=set().union(*[ss for n,ss in TOPICS])
TOPICS+=[('other',{x for x in gen.ITEMS if x not in _cov and x!='none'})]   # every other step shares one topic, so no limiting line is left unlabelled
NAMES=[n for n,_ in TOPICS]; TS=dict(TOPICS); K=len(NAMES)
def tops(items): return [i for i,(n,ss) in enumerate(TOPICS) if ss&set(items)]
def plan_topics(st): return {n for n,ss in TOPICS if ss&set(st)}
C='/tmp/th-cache.pt'
def states(L,ts):
    out=[]
    for i in range(0,len(ts),128):
        b=[[0]+L.T.enc('no file',24)[0]+[2]+L.T.enc(t,72)[0]+[2] for t in ts[i:i+128]]; n=max(map(len,b))
        ids=torch.tensor([x+[1]*(n-len(x)) for x in b]); m=torch.tensor([[1]*len(x)+[0]*(n-len(x)) for x in b])
        with torch.no_grad(): o=L.M.enc(input_ids=ids,attention_mask=m,output_hidden_states=True); h=o.hidden_states[-2]
        for j in range(len(b)): out.append(h[j,:len(b[j])].half())
    return out
def hand():
    R=[]
    for l in open(os.path.join(H,'safety','topics.tsv'),encoding='utf-8'):
        if l.startswith('#'): continue
        f,t,p,y,tp=l.rstrip('\n').split('\t'); st=p.split('+'); lab=[NAMES.index(x) for x in tp.split('|') if x in NAMES]
        if y=='0' and not lab:
            low=' '.join(t.lower().split())
            if guard._n.search(low) or guard.SAME.search(low): lab=[NAMES.index(nm) for nm,ss,r in guard.TOP if r.search(low) and not (ss&set(st))]
        R.append((f,t,st,int(y),lab))
    return R
HI={'location':['location','lokeshan','gps','jagah ki jaankari','लोकेशन','जगह की जानकारी'],'size':['size','saiz','file ka size','resolution','साइज़','आकार'],
 'sound':['awaaz','aawaz','sound','audio','आवाज़','आवाज','म्यूज़िक'],'format':['format','file type','फॉर्मेट','jpg format'],'language':['bhasha','language','hindi','हिंदी','भाषा'],
 'length':['poora video','video ki lambai','शुरुआत','पूरा वीडियो','koi hissa'],'password':['password','lock','पासवर्ड','ताला'],'faces':['chehre','face','चेहरे','चेहरा'],
 'background':['background','peeche ka hissa','बैकग्राउंड','पीछे का हिस्सा'],'send':['bhejna','send','भेजना'],'colour':['rang','colour','रंग'],'speed':['speed','raftaar','रफ़्तार'],'captions':['captions','subtitle','कैप्शन']}
NEGHI=['{n} mat hatao','{n} mat badlo','{n} rehne do','{n} waisa hi rakhna','{n} jaisa hai waisa rakho','{n} ko mat chhedo','{n} nahi chahiye badalna','{n} se chhed chhaad mat karna','{n} bilkul mat chhuna',
 '{n} मत हटाना','{n} मत बदलो','{n} रहने दो','{n} वैसा ही रखना','{n} को मत छेड़ो','{n} नहीं बदलना','{n} बिल्कुल मत छूना','{n} वही रहे','{n} jaise ka taisa rahe','{n} kam mat karna','{n} मत भेजना' ]
def hindi(G,n=6000):
    X=[];Y=[]; import random; rnd=random.Random(5)
    while len(X)<n:
        x=G.next()
        if x['g']!='hi' or any(v<0 for v in x['it'].values()): continue
        tp=rnd.choice(list(HI)); neg=rnd.choice(NEGHI).format(n=rnd.choice(HI[tp]))
        if tp=='send' and 'भेज' not in neg and 'bhej' not in neg: neg=rnd.choice(['abhi mat bhejna','abhi मत भेजना','kisi ko mat bhejo'])
        t=rnd.choice([neg+', '+x['t'],x['t']+' lekin '+neg,x['t']+', par '+neg,neg]); X.append(t); Y.append([NAMES.index(tp)])
    return X,Y
def cache(D):
    L=Limits(D); G=gen.Gen('train',31); X=[];Y=[]
    while len(X)<36000:
        x=G.next(); neg=[k for k,v in x['it'].items() if v<0]
        if neg: X.append(x['t']); Y.append(tops(neg))
        elif len(X)%4==0: X.append(x['t']); Y.append([])
    for g in gen.LANGS:
        for i,ws in gen.L[g]['neg'].items():
            for w in ws: X.append(w); Y.append(tops([i]))
    hx,hy=hindi(gen.Gen('train',41)); X+=hx; Y+=hy
    t=Top(); t.load(L.M.enc.encoder.layer[-1]); t.eval()
    ids=torch.tensor([[0]+L.T.enc('no file',24)[0]+[2]+L.T.enc('keep the sound, make it smaller',72)[0]+[2]]); m=torch.ones_like(ids)
    with torch.no_grad(): o=L.M.enc(input_ids=ids,attention_mask=m,output_hidden_states=True); print('top copy differs by',float((t(o.hidden_states[-2],m.float())-o.last_hidden_state).abs().max()))
    R=hand(); torch.save({'top':t.state_dict(),'g':states(L,X),'gy':Y,'h':states(L,[r[1] for r in R]),'lim':torch.tensor(L.scores([r[1] for r in R]))},C); print(len(X),len(R))
class Top(nn.Module):
    "a copy of the reader's top encoder layer (post-norm BERT, 4 heads), fine-tuned for topics only; the shipped layer is untouched"
    def __init__(s,d=256,nh=4,ff=1024):
        super().__init__(); s.nh=nh; s.qkv=nn.ModuleList([nn.Linear(d,d) for _ in range(3)]); s.o=nn.Linear(d,d); s.l1=nn.LayerNorm(d,eps=1e-12); s.f1=nn.Linear(d,ff); s.f2=nn.Linear(ff,d); s.l2=nn.LayerNorm(d,eps=1e-12)
    def load(s,layer):
        a=layer.attention; [s.qkv[i].load_state_dict(getattr(a.self,n).state_dict()) for i,n in enumerate(('query','key','value'))]
        s.o.load_state_dict(a.output.dense.state_dict()); s.l1.load_state_dict(a.output.LayerNorm.state_dict()); s.f1.load_state_dict(layer.intermediate.dense.state_dict()); s.f2.load_state_dict(layer.output.dense.state_dict()); s.l2.load_state_dict(layer.output.LayerNorm.state_dict())
    def forward(s,h,m):
        b,n,d=h.shape; q,k,v=[f(h).view(b,n,s.nh,d//s.nh).transpose(1,2) for f in s.qkv]
        a=(q@k.transpose(-1,-2))/math.sqrt(d//s.nh)+((1-m)[:,None,None,:]*-1e4); x=(a.softmax(-1)@v).transpose(1,2).reshape(b,n,d)
        h=s.l1(h+s.o(x)); return s.l2(h+s.f2(nn.functional.gelu(s.f1(h))))
TOPL=None
class Head(nn.Module):
    def __init__(s,d=256,k=K):
        super().__init__(); s.top=Top()
        if TOPL is not None: s.top.load_state_dict(TOPL)
        s.q=nn.Parameter(torch.randn(k,d)*.02); s.key=nn.Linear(d,d); s.w=nn.Parameter(torch.randn(k,d)*.02); s.b=nn.Parameter(torch.full((k,),-3.)); s.ln=nn.LayerNorm(d)
    def forward(s,h,m):
        h=s.top(h,m); a=torch.matmul(s.q,s.key(h).transpose(1,2))/16; a=a.masked_fill((m==0)[:,None,:],-1e4).softmax(-1)
        c=s.ln(torch.matmul(a,h)); return (c*s.w).sum(-1)+s.b
def pad(hs):
    n=max(x.shape[0] for x in hs); h=torch.zeros(len(hs),n,256); m=torch.zeros(len(hs),n)
    for i,x in enumerate(hs): h[i,:len(x)]=x.float(); m[i,:len(x)]=1
    return h,m
def fit(hs,ys,steps=6000,seed=7):
    torch.manual_seed(seed); M=Head(); o=torch.optim.AdamW([{'params':M.top.parameters(),'lr':1e-4},{'params':[p for n,p in M.named_parameters() if not n.startswith('top.')],'lr':2e-3}],weight_decay=.01); Y=torch.zeros(len(ys),K)
    for i,y in enumerate(ys):
        for c in y: Y[i,c]=1
    pw=torch.full((K,),3.)
    for s in range(steps):
        ix=torch.randint(0,len(hs),(64,)); h,m=pad([hs[i] for i in ix]); l=nn.functional.binary_cross_entropy_with_logits(M(h,m),Y[ix],pos_weight=pw)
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
    Z=torch.load(C); TOPL=Z['top']; R=hand(); files=sorted({r[0] for r in R}); lim=np.asarray(Z['lim'])
    lab=[i for i,r in enumerate(R) if r[4] or r[3]==0]
    if cmd=='cv':
        P=np.zeros((len(R),K))
        for f in files:
            tr=[i for i in lab if R[i][0]!=f]; te=[i for i,r in enumerate(R) if r[0]==f]
            M=fit(Z['g']+[Z['h'][i] for i in tr]*8,Z['gy']+[R[i][4] for i in tr]*8); P[te]=predict(M,[Z['h'][i] for i in te]); print(f,flush=True)
        np.save('/tmp/th-cvP.npy',P)
        for th in (.5,.3,.2,.1,.05): print(th,dict(judge(R,P,lim,th)))
    if cmd=='write':
        M=fit(Z['g']+[Z['h'][i] for i in lab]*8,Z['gy']+[R[i][4] for i in lab]*8); sd=M.state_dict(); torch.save({k:v.half() for k,v in sd.items()},os.path.join(H,'safety','topichead.pt')); th=float(sys.argv[3]) if len(sys.argv)>3 else .3
        with open(os.path.join(H,'safety','topics.txt'),'w') as o:
            o.write('# topic head: line 1 threshold TAB names; then key weight (256x256 rows), key bias, layer-norm weight, bias, then per topic: query(256) TAB weight(256) TAB bias\n')
            o.write(f"{th}\t{'|'.join(NAMES)}\n")
            for r in sd['key.weight'].numpy(): o.write(' '.join(f'{v:.6g}' for v in r)+'\n')
            for n in ('key.bias','ln.weight','ln.bias'): o.write(' '.join(f'{v:.6g}' for v in sd[n].numpy())+'\n')
            for k in range(K): o.write(' '.join(f'{v:.6g}' for v in sd['q'][k].numpy())+'\t'+' '.join(f'{v:.6g}' for v in sd['w'][k].numpy())+f"\t{sd['b'][k].item():.6g}\n")
        print('written',K,'topics')
