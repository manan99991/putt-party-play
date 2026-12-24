"""Letters into word pieces: the best-scoring way to cut the sentence (what SentencePiece's unigram does), small enough to write again in Swift and Kotlin.
The same list of pieces, scores and rules on both phones. Gives each piece's place in the sentence, for the values."""
import unicodedata,math
BOS,PAD,EOS,UNK=0,1,2,3
def plain(s):
    """One character in, one or more out, with where each came from."""
    out=[];at=[]
    for i,c in enumerate(s):
        for d in unicodedata.normalize('NFKC',c).lower(): out.append(d); at.append(i)
    return out,at
class Tok:
    def __init__(s,path):
        s.v={}; s.sc=[]
        for i,l in enumerate(open(path,encoding='utf8')):
            p,x=l.rstrip('\n').rsplit('\t',1); s.v[p]=i; s.sc.append(float(x))
        s.max=max(map(len,s.v)); s.unk=min(s.sc)-10
    def enc(s,text,limit=80):
        c,at=plain(text); t=[];w=[]; sp=True
        for ch,i in zip(c,at):
            if ch.isspace(): sp=True; continue
            if sp: t.append('\u2581'); w.append(i); sp=False
            t.append(ch); w.append(i)
        n=len(t); t=''.join(t); best=[0.0]+[-1e18]*n; back=[(0,UNK)]*(n+1)
        for i in range(n):
            b=best[i]
            if b<-1e17: continue
            for j in range(i+1,min(n,i+s.max)+1):
                k=s.v.get(t[i:j])
                if k is not None and k>UNK:
                    x=b+s.sc[k]
                    if x>best[j]: best[j]=x; back[j]=(i,k)
            if b+s.unk>best[i+1]: best[i+1]=b+s.unk; back[i+1]=(i,UNK)
        ids=[];sp=[]; j=n
        while j>0:
            i,k=back[j]; a=i+1 if t[i]=='\u2581' and j>i+1 else i
            ids.append(k); sp.append((w[a],w[j-1]+1)); j=i
        return ids[::-1][:limit],sp[::-1][:limit]
