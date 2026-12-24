"""Scores a trained reader. python check.py folder [file of id<TAB>answer<TAB>forbidden<TAB>sentence] : with a file, only the counts are printed (a sealed set stays sealed)."""
import sys,time,json,numpy as np,onnxruntime as ort,gen,tok,score
D=sys.argv[1]; T=tok.Tok(D+'/pieces.tsv')
def sess(f,n):
    o=ort.SessionOptions(); o.intra_op_num_threads=n; return ort.InferenceSession(D+'/'+f,o,providers=['CPUExecutionProvider'])
def ids(t,c=None): a=T.enc(gen.head(c),24)[0]; b,sp=T.enc(t,72); return [0]+a+[2]+b+[2],len(a)+2,sp
def run(S,t,c=None):
    i,o,sp=ids(t,c); r=S.run(None,{'ids':np.array([i]),'mask':np.ones((1,len(i)),dtype=np.int64)}); return [x[0] for x in r],o,sp
S=sess('reader-int8.onnx',2)
def of(rows): return [(a,s,k,no,score.plans(*run(S,s.lower())[0][2:5])) for a,k,no,s in rows]
short=sys.argv[2:]==['short']
if len(sys.argv)>2 and not short:
    score.report(sys.argv[2],of([l.rstrip('\n').split('\t') for l in open(sys.argv[2]) if l.count('\t')==3])); sys.exit()
rows=[l.rstrip('\n').split('\t') for l in open(gen.D+'/sets1-9.tsv')]
import os
for f in[x for x in('reader.onnx','reader-int8.onnx') if os.path.exists(D+'/'+x)]:
    if short and f=='reader.onnx': continue
    S=sess(f,2); bad=score.report('sets 1 to 9, '+f,of(rows))
def words(rows):
    a=b=0; miss=[]
    for g,q,k in rows:
        o=run(S,q)[0]; k=k.split(','); top=[gen.ROUTES[i] for i in np.argsort(-o[5])[:3]]; a+=top[0] in k; b+=any(x in k for x in top)
        if top[0] not in k: miss.append(f'{q}: {top}')
    return a,b,len(rows),miss
def file():
    out=[]
    for i,l in enumerate(open(gen.D+'/withfile.tsv')):
        c,q,k=l.rstrip('\n').split('\t'); c=c.split(); out.append((f'{score.lang(q)}:{i}',c[0]+' '+' '.join(c[2:])+' / '+q,k,'',score.plans(*run(S,q,(c[0],c[1],c[2:]))[0][2:5])))
    return out
a,b,n,miss=words([l.rstrip('\n').split('\t') for l in open(gen.D+'/search.tsv')]); print(f'\nsearch words: first {a}, in the first three {b}, of {n}')
fb=score.report('a file and a few words',file())
if short: sys.exit()
print('\n'.join(miss)); print('\n'.join(' | '.join(x) for x in fb)); print()
for b in bad: print(' | '.join(b))
for n in(1,2):
    S=sess('reader-int8.onnx',n); t=[]
    for _,_,_,s in rows*2: a=time.perf_counter(); run(S,s); t.append(time.perf_counter()-a)
    t.sort(); print(f'time a sentence, {n} thread(s): middle {t[len(t)//2]*1000:.1f} ms, slowest in a hundred {t[int(len(t)*.99)]*1000:.1f} ms')
# the part kept apart: phrases never trained on
G=gen.Gen('check',999); ex=[]; seen=set()
while len(ex)<6000:
    x=G.next()
    if x['t'] not in seen: seen.add(x['t']); ex.append(x)
kept=[]; w=[0,0]; wr=[0,0]; wm={}; r1=[0,0,0]; st=[0,0]; sp=[0,0,0]; f=[0,0]
for x in ex:
    o,off,pl=run(S,x['t'],x['ctx']); ok=gen.WANT[int(o[0].argmax())]==x['want']; a=wm.setdefault(x['want'],[0,0]); a[0]+=ok; a[1]+=1
    st[0]+=gen.START[int(o[1].argmax())]==x['start']; st[1]+=1
    if x['rt']:
        k=[gen.ROUTES[i] for i in np.argsort(-o[5])[:3]]; r1[2]+=1; r1[0]+=k[0] in x['rt']; r1[1]+=any(i in x['rt'] for i in k)
    if x['src']=='tool': wr[1]+=1; wr[0]+=k[0] in x['rt']
    if x['src'][:2] not in('do','ne','fi'): got=None
    if x['plan'] and x['ord']:
        no=[i for i,v in x['it'].items() if v<0]; kept.append((x['g']+':'+x['src'],x['t'],'+'.join(x['ord']),no[0] if no else '',score.plans(*o[2:5])))
        if x['src']=='file': f[1]+=1; f[0]+=score.right(kept[-1][4][0],kept[-1][2])
    got=[(s,e,n) for n,s,e in score.spans(x['t'],pl,o[6].argmax(-1)[off:off+len(pl)])]
    if x['src'][:2] not in('do','ne','fi'): got=None
    if x['plan'] and x['ord']:
        no=[i for i,v in x['it'].items() if v<0]; kept.append((x['g']+':'+x['src'],x['t'],'+'.join(x['ord']),no[0] if no else '',score.plans(*o[2:5])))
        if x['src']=='file': f[1]+=1; f[0]+=score.right(kept[-1][4][0],kept[-1][2])
    tg=o[6].argmax(-1)[off:off+len(pl)]; got=[]; last='O'
    for (a,b),k in zip(pl,tg):
        n=gen.TAGS[k]
        if n!='O' and last==n and got: got[-1][1]=b
        elif n!='O': got.append([a,b,n])
        last=n
    if x['src'][:2] not in('do','ne','fi'): continue
    g=lambda q:set((x['t'][a:b].strip(' ,.!?。、，"“”「」'),n) for a,b,n in q); A,B=g(x['sp']),g(got); sp[0]+=len(A&B); sp[1]+=len(B); sp[2]+=len(A)
score.report('kept apart',[(a.split(':')[0]+':',b,c,d,e) for a,b,c,d,e in kept]); 
by={}
for a,b,c,d,e in kept: t=by.setdefault(a.split(':')[1],[0,0]); t[1]+=1; t[0]+=score.right(e[0],c)
print('by sort',{k:f'{a}/{b}' for k,(a,b) in by.items()}); print('what they want',{k:f'{a}/{b}' for k,(a,b) in wm.items()}); print('starts with',st); print('search: first',r1[0],'in the first three',r1[1],'of',r1[2],'; tool names and words first',wr); print('the file decides',f); print('values right',sp[0],'given',sp[1],'there',sp[2])
