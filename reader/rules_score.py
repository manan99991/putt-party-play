import sys,score,gen
r={l.split('\t')[0]:l.rstrip('\n').split('\t')[1].split('|') for l in open(sys.argv[1])}
rows=[l.rstrip('\n').split('\t') for l in open(sys.argv[2] if len(sys.argv)>2 else gen.D+'/sets1-9.tsv')]
bad=score.report("today's rules",[(a,s,k,no,[x.split('+') for x in r.get(a,['none'])]) for a,k,no,s in rows])
for b in bad: print(' | '.join(b))
