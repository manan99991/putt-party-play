"""The learned 'this sentence limits or forbids something' check, on the from-zero reader (the phone's model).
python safety/limits.py model-folder answers.tsv > scores.tsv   (id TAB score; needs torch). The gate asks when the word lists
OR this score (>= the threshold in limits.txt) fire; the reader may only act or be highlighted when both are silent."""
import sys,os,numpy as np,torch; sys.dont_write_bytecode=True; H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
from transformers import BertConfig,BertModel
import gen,tok
from model import Reader
def head(p=os.path.join(H,'safety','limits.txt')):
    L=[l.rstrip('\n').split('\t') for l in open(p) if not l.startswith('#')]; th,b=float(L[0][0]),float(L[0][1]); A=np.array([[float(x) for x in r] for r in L[1:]])
    return th,b,A[:,0],A[:,1],A[:,2]
class Limits:
    def __init__(s,D):
        torch.set_num_threads(4); s.T=tok.Tok(D+'/pieces.tsv'); nv=sum(1 for _ in open(D+'/pieces.tsv',encoding='utf8'))
        enc=BertModel._from_config(BertConfig(vocab_size=nv,hidden_size=256,num_hidden_layers=4,num_attention_heads=4,intermediate_size=1024,max_position_embeddings=128,pad_token_id=1),attn_implementation='sdpa'); enc.pooler=None
        s.M=Reader(enc,256,len(gen.ITEMS),len(gen.ROUTES),len(gen.TAGS),len(gen.WANT),len(gen.START)); s.M.load_state_dict(torch.load(D+'/state.pt',map_location='cpu')['m'],strict=False); s.M.eval()
        s.th,s.b,s.mu,s.sd,s.w=head()
    def vec(s,ts):
        M=s.M; out=[]
        for i in range(0,len(ts),256):
            b=[[0]+s.T.enc('no file',24)[0]+[2]+s.T.enc(t,72)[0]+[2] for t in ts[i:i+256]]; L=max(map(len,b))
            ids=torch.tensor([x+[1]*(L-len(x)) for x in b]); mask=torch.tensor([[1]*len(x)+[0]*(L-len(x)) for x in b])
            with torch.no_grad():
                h=M.enc(input_ids=ids,attention_mask=mask).last_hidden_state; no=(mask==0)
                p=M.pool(h).squeeze(-1).masked_fill(no,-1e4).softmax(-1); g=torch.matmul(p[:,None,:],h).squeeze(1)+h[:,0]
                a=torch.matmul(M.q,M.key(h).transpose(1,2))/16; a=a.masked_fill(no[:,None,:],-1e4).softmax(-1); c=M.mix(torch.matmul(a,h)); off=(c*M.off).sum(-1)+M.bf
            out.append(torch.cat([g,off.max(-1,keepdim=True).values,off.topk(3,-1).values],-1).numpy())
        return np.concatenate(out)
    def scores(s,ts):
        z=s.b+((s.vec(ts)-s.mu)/s.sd)@s.w; return 1/(1+np.exp(-z))
if __name__=='__main__':
    L=Limits(sys.argv[1]); rows=[l.rstrip('\n').split('\t') for l in open(sys.argv[2],encoding='utf-8') if l.strip()]
    for r,v in zip(rows,L.scores([r[-1] if len(r)==4 else r[0] for r in rows])): print(f"{r[0]}\t{v:.6f}")
