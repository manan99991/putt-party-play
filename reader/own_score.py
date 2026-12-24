"""What the app itself would build with the reader: python own_score.py own.tsv answers.tsv"""
import sys,re,gen,score,both
from collections import Counter
O={l.split('\t')[0]:l.rstrip('\n').split('\t') for l in open(sys.argv[1])}
def got(s,b):
    m=re.match(r'built (\S*)',b); return m.group(1).split('+')+(['none'] if 'none' in s.split('+') else []) if m else s.split('+') if b=='tool' else None
t={};c=Counter();ex=[]
for l in open(sys.argv[2]):
    i,k,no,s=l.rstrip('\n').split('\t')
    if i not in O: continue
    _,how,a,ab,b,bb=O[i]; g=score.lang(s,i); c[ab.split(' ')[0]]+=1; pa=got(a,ab); pb=got(b,bb)
    if ab=='NOT BUILT' and len(ex)<25: ex.append((s,a))
    for z in('all',g):
        x=t.setdefault(z,dict(n=0,right=0,asked=0,both=0,wrong=0,opp=0)); x['n']+=1
        if how=='plan' and pa: ok=score.right(pa,k); x['right']+=ok; x['wrong']+=not ok; x['opp']+=score.opposite(pa,k,no)
        else: x['asked']+=1; x['both']+=any(p and score.right(p,k) for p in(pa,pb))
both.show('built by the app itself',t); print(c); 
if len(sys.argv)>3: print('\n'.join(' | '.join(e) for e in ex))
