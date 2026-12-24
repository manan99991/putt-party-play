"""A fixed part of the sentences kept apart, 110 a language, for the rules and the reader alike. A tool of Tenzy's that does the step counts as well."""
import gen,itertools,sys
G=gen.Gen('check',4242); n={g:0 for g in gen.LANGS}; seen=set(); out=[]
def ways(i): return [i]+['@'+h for h in gen.HOME.get(i,[])]
while min(n.values())<110:
    x=G.next(); g=x['g']
    if n[g]>=110 or not x['ord'] or not x['plan'] or x['ctx'] or x['src'] not in('do1','do2','do3','neg','none') or x['t'] in seen or '\t' in x['t']: continue
    seen.add(x['t']); n[g]+=1; no=[i for i,v in x['it'].items() if v<0]; st=x['ord']+(['none'] if x['it'].get('none',0)>0 and 'none' not in x['ord'] else [])
    out.append('\t'.join([f'{g}:{n[g]}','|'.join('+'.join(w) for w in itertools.islice(itertools.product(*map(ways,st)),40)),no[0] if no else '',x['t']]))
open(gen.D+'/apart.tsv','w').write('\n'.join(out)+'\n'); print(len(out))
