import torch,torch.nn as nn,math
class Reader(nn.Module):
    """One pass, no loop: the encoder reads file marks + sentence; every step and tool looks for its own words in it."""
    def __init__(s,enc,d,items,routes,tags,want,start):
        super().__init__(); s.enc=enc; s.d=d
        s.q=nn.Parameter(torch.randn(items,d)*.02); s.key=nn.Linear(d,d)
        s.on=nn.Parameter(torch.randn(items,d)*.02); s.off=nn.Parameter(torch.randn(items,d)*.02); s.bo=nn.Parameter(torch.full((items,),-4.)); s.bf=nn.Parameter(torch.full((items,),-5.))
        s.mix=nn.Sequential(nn.Linear(d,d),nn.GELU(),nn.LayerNorm(d)); s.pos=nn.Linear(d,1)
        s.pool=nn.Linear(d,1); s.top=nn.Sequential(nn.Linear(d,d),nn.GELU(),nn.Dropout(.1))
        s.want=nn.Linear(d,want); s.start=nn.Linear(d,start); s.route=nn.Linear(d,routes); s.tag=nn.Linear(d,tags)
    def forward(s,ids,mask):
        h=s.enc(input_ids=ids,attention_mask=mask).last_hidden_state; no=(mask==0)
        a=torch.matmul(s.q,s.key(h).transpose(1,2))/math.sqrt(s.d); a=a.masked_fill(no[:,None,:],-1e4).softmax(-1)
        c=s.mix(torch.matmul(a,h)); on=(c*s.on).sum(-1)+s.bo; off=(c*s.off).sum(-1)+s.bf; order=s.pos(c).squeeze(-1)
        p=s.pool(h).squeeze(-1).masked_fill(no,-1e4).softmax(-1); g=s.top(torch.matmul(p[:,None,:],h).squeeze(1)+h[:,0])
        return s.want(g),s.start(g),on,off,order,s.route(g),s.tag(h)
