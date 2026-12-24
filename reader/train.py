"""Trains the reader and writes it small: python train.py zero|e5|e5-8 total_minutes out base part_minutes. Goes on from out/state.pt when it is there."""
import sys,os,time,math,random,json,multiprocessing as mp,numpy as np,torch,torch.nn.functional as F
import gen,tok,score
from model import Reader
KIND,MIN=sys.argv[1],float(sys.argv[2]); OUT=sys.argv[3]; BASE=sys.argv[4]; PART=float(sys.argv[5]); torch.manual_seed(7); torch.set_num_threads(os.cpu_count())
T=None
def init():
    global T; T=tok.Tok(OUT+'/pieces.tsv'); torch.set_num_threads(1)
def pack(x):
    a=T.enc(gen.head(x['ctx']),24)[0]; b,sp=T.enc(x['t'],72)
    ids=[0]+a+[2]+b+[2]; tg=[-100]*(len(a)+2)
    for s,e in sp:
        k=0
        for p,q,n in x['sp']:
            if s<q and e>p: k=gen.TAGS.index(n)
        tg.append(k if x['src'][:2] in('do','ne','fi','fl') and x['src']!='flow' else -100)
    tg.append(-100)
    return ids,tg,gen.WANT.index(x['want']),gen.START.index(x['start']),[(gen.IX[i],v) for i,v in x['it'].items()],[gen.IX[i] for i in x['ord'] if x['it'].get(i,0)>0],[gen.RX[i] for i in x['rt']],x['plan'],x['src']
def make(a):
    sp,seed,n=a; G=gen.Gen(sp,seed); return [pack(G.next()) for _ in range(n)]
def batch(b):
    n=max(len(x[0]) for x in b); B=len(b); ids=torch.full((B,n),1); m=torch.zeros(B,n,dtype=torch.long); tg=torch.full((B,n),-100)
    on=torch.zeros(B,len(gen.ITEMS)); off=torch.zeros_like(on); rt=torch.zeros(B,len(gen.ROUTES)); w=torch.zeros(B,dtype=torch.long); s=torch.zeros(B,dtype=torch.long); pm=torch.zeros(B); pa=[]
    for i,x in enumerate(b):
        k=len(x[0]); ids[i,:k]=torch.tensor(x[0]); m[i,:k]=1; tg[i,:k]=torch.tensor(x[1]); w[i]=x[2]; s[i]=x[3]; pm[i]=x[7]
        for j,v in x[4]: (on if v>0 else off)[i,j]=1
        for a in range(len(x[5])):
            for c in range(a+1,len(x[5])): pa.append((i,x[5][a],x[5][c]))
        for j in x[6]: rt[i,j]=1/len(x[6])
    return ids,m,tg,w,s,on,off,rt,pm,pa
def loss(o,b):
    ids,m,tg,w,s,on,off,rt,pm,pa=b; ow,os_,oo,of,od,orr,ot=o
    l=F.cross_entropy(ow,w)*.5+F.cross_entropy(os_,s)*.4
    l=l+((F.binary_cross_entropy_with_logits(oo,on,reduction='none',pos_weight=torch.tensor(1.6)).sum(1)+F.binary_cross_entropy_with_logits(of,off,reduction='none').sum(1))*pm).mean()
    l=l-(rt*orr.log_softmax(-1)).sum(1).mean()*.5+F.cross_entropy(ot.flatten(0,1),tg.flatten(),ignore_index=-100,reduction='sum')/max(1,int((tg!=-100).sum()))
    if pa:
        p=torch.tensor(pa); l=l+.3*F.softplus(od[p[:,0],p[:,1]]-od[p[:,0],p[:,2]]).mean()
    return l
if __name__=='__main__':
    from transformers import AutoModel,BertConfig,BertModel
    nv=sum(1 for _ in open(OUT+'/pieces.tsv',encoding='utf8'))
    if KIND!='zero':
        enc=AutoModel.from_pretrained(BASE,add_pooling_layer=False,attn_implementation='sdpa')
        if KIND=='e5-8': enc.encoder.layer=torch.nn.ModuleList([enc.encoder.layer[i] for i in(0,1,3,4,6,7,9,11)])
        keep=[int(x) for x in open(OUT+'/keep.txt')]
        e=enc.embeddings.word_embeddings.weight.data[keep].clone(); enc.embeddings.word_embeddings=torch.nn.Embedding(nv,e.shape[1],padding_idx=1); enc.embeddings.word_embeddings.weight.data=e; enc.embeddings.word_embeddings.weight.requires_grad=False; d=e.shape[1]; lr=1.2e-4
    else:
        d=256; enc=BertModel._from_config(BertConfig(vocab_size=nv,hidden_size=d,num_hidden_layers=4,num_attention_heads=4,intermediate_size=1024,max_position_embeddings=128,pad_token_id=1),attn_implementation='sdpa'); enc.pooler=None; lr=5e-4
    M=Reader(enc,d,len(gen.ITEMS),len(gen.ROUTES),len(gen.TAGS),len(gen.WANT),len(gen.START)); print(KIND,sum(p.numel() for p in M.parameters())/1e6,'M numbers',nv,'pieces',flush=True)
    was=torch.load(OUT+'/state.pt') if os.path.exists(OUT+'/state.pt') else None
    if was: M.load_state_dict(was['m'],strict=False)
    hp=[p for n,p in M.named_parameters() if not n.startswith('enc.')]; opt=torch.optim.AdamW([{'params':[p for p in enc.parameters() if p.requires_grad],'lr':lr},{'params':hp,'lr':1e-3}],weight_decay=.01); base=[g['lr'] for g in opt.param_groups]
    pool=mp.Pool(max(1,os.cpu_count()-1),init); seed=was['seed']+50 if was else 100; todo=[pool.apply_async(make,(('train',seed+i,6000),)) for i in range(4)]; seed+=4
    def save(tell=False):
        M.eval()
        a=torch.randint(4,nv,(2,17)); torch.onnx.export(M,(a,torch.ones_like(a)),OUT+'/reader.onnx',input_names=['ids','mask'],output_names=['want','start','on','off','order','route','tag'],dynamic_axes={k:{0:'b',1:'n'} for k in('ids','mask','tag')}|{k:{0:'b'} for k in('want','start','on','off','order','route')},opset_version=17,dynamo=False)
        from onnxruntime.quantization import quantize_dynamic,QuantType
        quantize_dynamic(OUT+'/reader.onnx',OUT+'/reader-int8.onnx',weight_type=QuantType.QInt8,per_channel=False,op_types_to_quantize=['MatMul','Gather'])
        if tell:
         for f in('reader.onnx','reader-int8.onnx','pieces.tsv'): print(f,round(os.path.getsize(OUT+'/'+f)/1e6,1),'MB')
        M.train()
    if was: opt.load_state_dict(was['o']); print('goes on after',round(was['t'],1),'minutes',flush=True)
    else: save(); print('it can be written out',flush=True)
    fl=open('/proc/cpuinfo').read(); bf='avx512_bf16' in fl or 'amx_bf16' in fl; print('half numbers',bf,flush=True)
    t0=time.time()-(was['t']*60 if was else 0); end=min(t0+MIN*60,time.time()+PART*60); step=was['step'] if was else 0; ema=was['ema'] if was else 0; seen=was['seen'] if was else 0; M.train()
    if end<=time.time()+5: print('nothing left to train'); pool.terminate(); sys.exit()
    while time.time()<end:
        d_=todo.pop(0).get(); todo.append(pool.apply_async(make,(('train',seed,6000),))); seed+=1
        d_.sort(key=lambda x:len(x[0])+random.random()*4); bs=[d_[i:i+64] for i in range(0,len(d_),64)]; random.shuffle(bs)
        for b in bs:
            f=(time.time()-t0)/(MIN*60); k=min(1,(step+1)/400)*max(.02,1-f)
            for g,l in zip(opt.param_groups,base): g['lr']=l*k
            x=batch(b)
            with torch.autocast('cpu',dtype=torch.bfloat16,enabled=bf): o=M(x[0],x[1])
            l=loss([q.float() for q in o],x); opt.zero_grad()
            if not torch.isfinite(l): print('left out a batch',step,flush=True); continue
            l.backward(); torch.nn.utils.clip_grad_norm_(M.parameters(),1.); opt.step(); step+=1; seen+=len(b); ema=float(l) if not ema else .99*ema+.01*float(l)
            if step%500==0: print(f'{(time.time()-t0)/60:.0f} min, step {step}, sentences {seen}, loss {ema:.3f}',flush=True)
            if time.time()>end: break
    pool.terminate(); print(f'stops at {(time.time()-t0)/60:.0f} min, step {step}, sentences {seen}, loss {ema:.3f}',flush=True)
    frozen={n for n,p in M.named_parameters() if not p.requires_grad}
    torch.save({'m':{k:v for k,v in M.state_dict().items() if k not in frozen},'o':opt.state_dict(),'t':(time.time()-t0)/60,'step':step,'seen':seen,'ema':ema,'seed':seed},OUT+'/state.pt')
    save(True)
