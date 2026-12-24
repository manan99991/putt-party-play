"""The rules and the reader together. Agree: the plan. Differ: the surer one when the checks pass, else one short question with both as choices.
python both.py folder rules.tsv [answers.tsv]. With a file of your own only counts are printed."""
import sys,numpy as np,gen,tok,score,onnxruntime as ort
D,RU=sys.argv[1:3]; KEY=sys.argv[3] if len(sys.argv)>3 else gen.D+'/sets1-9.tsv'
T=tok.Tok(D+'/pieces.tsv'); S=ort.InferenceSession(D+'/reader-int8.onnx',providers=['CPUExecutionProvider'])
R={l.split('\t')[0]:l.rstrip('\n').split('\t') for l in open(RU)}
def read(t,c=None):
    i=[0]+T.enc(gen.head(c),24)[0]+[2]+T.enc(t,72)[0]+[2]; return [x[0] for x in S.run(None,{'ids':np.array([i]),'mask':np.ones((1,len(i)),dtype=np.int64)})]
sig=score.sig
def sure(o,steps):
    """How likely the whole plan is: every step in it and every step left out."""
    on=np.where(o[3]>0,-9.,o[2]); s={gen.IX[x] for x in steps}
    return float(np.exp(sum(np.log(sig(v if i in s else -v)+1e-9) for i,v in enumerate(on))))
def fits(steps):
    """Each step can work with what the one before it makes (photos, pages, links and films are read or listened to first)."""
    k=None
    for x in steps:
        if x[0]=='>' or x=='none': continue
        t=gen.TAKES.get(x)
        if k and t and t not in(k,'none') and not(t in('text','link','photo') and k in('text','photo','pdf')) and not(t=='text' and k in('audio','video')) and not(t=='audio' and k=='video') and not(t=='photo' and k=='photo'): return False
        g=gen.GIVES.get(x,'none'); k=g if g!='none' else k
    return True
AGAINST=[('videoMute','videoAudio'),('pdfLock','@pdfprotect'),('enhance','@media'),('videoRotate','videoVertical')]
def clash(a,b):
    """The two mean each other's reverse, or one does what the other says must not happen."""
    a,b=set(score.norm(a)),set(score.norm(b)); return any((x in a and x not in b and y in b) or (y in a and y not in b and x in b) for x,y in AGAINST[:2])
def answer(i,s,line):
    """('plan',[steps]) or ('ask',[a,b])"""
    o=read(s); mine=score.plans(o[2],o[3],o[4]); r=R.get(i,[i,'none']); ru=[x.split('+') for x in r[1].split('|')]; rsure=len(r)<3 or r[2]=='1'; no={gen.ITEMS[k] for k in np.where(o[3]>0)[0]}
    asks=ru[0]==['?']; first=ru[1] if asks and len(ru)>1 else ru[0]
    a,b=mine[0],first
    if frozenset(score.norm(a))==frozenset(score.norm(b)): return 'plan',[a],'agree'
    p=sure(o,a); ok=fits(a) and not clash(a,b)
    if first==['none'] and p>=LINE2 and ok: return 'plan',[a],'reader'
    if ok and p>=LINE and not(rsure and set(score.norm(b))-set(score.norm(a))-{'none'} and p<LINE3): return 'plan',[a],'reader'
    if a==['none'] and not asks and rsure: return 'plan',[b],'rules'
    if p<LOW and not asks and rsure and not(set(b)&no): return 'plan',[b],'rules'
    return 'ask',[a,b],'ask'
def run(show=False):
    rows=[l.rstrip('\n').split('\t') for l in open(KEY) if l.count('\t')==3]; t={}; miss=[]
    for i,k,no,s in rows:
        kind,ps,by=answer(i,s,LINE); g=score.lang(s)
        for z in('all',g):
            c=t.setdefault(z,dict(n=0,right=0,asked=0,both=0,wrong=0,opp=0)); c['n']+=1
            if kind=='plan':
                ok=score.right(ps[0],k); c['right']+=ok; c['wrong']+=not ok; op=score.opposite(ps[0],k,no); c['opp']+=op
                if z=='all' and not ok: miss.append((i,s,by,'+'.join(ps[0]),k,'OPPOSITE' if op else ''))
            else:
                h=any(score.right(p,k) for p in ps); c['asked']+=1; c['both']+=h
                if z=='all' and not h: miss.append((i,s,'ask','+'.join(ps[0])+' / '+'+'.join(ps[1]),k,''))
    return t,miss
def show(name,t):
    print('\n==',name); print('%-5s %4s %6s %7s %18s %6s %9s'%('','of','right','asked','right one offered','wrong','opposite'))
    for g,c in t.items(): print('%-5s %4d %6d %7d %18d %6d %9d'%(g,c['n'],c['right'],c['asked'],c['both'],c['wrong'],c['opp']))
LINE,LINE2,LINE3,LOW=.8,.6,.98,.2                        # chosen on sets 1 to 9, before any sealed set
if __name__=='__main__':
    t,m=run(); show('rules and reader together',t)
    if len(sys.argv)<4:
        for x in m: print(' | '.join(x))
        for LINE,LINE2,LINE3,LOW in ((.5,.4,.9,.15),(.6,.5,.95,.15),(.7,.5,.95,.2),(.7,.6,.98,.1),(.8,.6,.98,.2),(.9,.7,.99,.1)):
            c=run()[0]['all']; print((LINE,LINE2,LINE3,LOW),c)
