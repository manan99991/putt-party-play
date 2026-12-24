"""Keeps the word pieces our nine languages and our own sentences use, out of the 250,000 in the open model's list."""
import sys,collections
from sentencepiece import sentencepiece_model_pb2 as P
import tok,gen
from wordfreq import top_n_list
src,out,keepf=sys.argv[1:4]
m=P.ModelProto(); m.ParseFromString(open(src,'rb').read())
full='/tmp/full.tsv'
with open(full,'w',encoding='utf8') as f:
    f.write('<s>\t0\n<pad>\t0\n</s>\t0\n<unk>\t0\n')
    for i,p in enumerate(m.pieces):
        if i<3: continue
        f.write(p.piece.replace('\t',' ').replace('\n',' ')+'\t%.6f\n'%p.score)
old=[0,1,2,3]+[i+1 for i in range(3,len(m.pieces))]                 # our place -> the model's own number
T=tok.Tok(full); c=collections.Counter()
for g,n in dict(en=45000,de=30000,es=30000,fr=30000,it=30000,pt=30000,hi=25000,ja=30000,zh=30000).items():
    for w in top_n_list(g,n):
        for x in {w,tok.unicodedata.normalize('NFC',gen.strip_acc(w))}:
            for i in T.enc(x)[0]: c[i]+=1
        if g in('ja','zh'):
            for i in T.enc('\u0001'+w)[0]: c[i]+=1
            for i in T.enc(w)[0]: pass
for s in(1,2):
    G=gen.Gen('train' if s==1 else 'check',s)
    for _ in range(120000):
        x=G.next()
        for i in T.enc(gen.head(x['ctx']))[0]+T.enc(x['t'])[0]: c[i]+=1
pieces=[l.rstrip('\n').rsplit('\t',1) for l in open(full,encoding='utf8')]
def script(p):
    return all(ch=='\u2581' or ord(ch)<0x250 or 0x900<=ord(ch)<0x980 or 0x3000<=ord(ch)<0x3100 or 0x4e00<=ord(ch)<0xa000 or 0x2010<=ord(ch)<0x2030 for ch in p)
keep=[0,1,2,3]+[i for i in range(4,len(pieces)) if c[i]>0 or (len(pieces[i][0].strip('\u2581'))<=1 and script(pieces[i][0]))]
with open(out,'w',encoding='utf8') as f:
    for i in keep: f.write(pieces[i][0]+'\t'+pieces[i][1]+'\n')
open(keepf,'w').write('\n'.join(str(old[i]) for i in keep))
print('pieces kept',len(keep),'of',len(pieces))
