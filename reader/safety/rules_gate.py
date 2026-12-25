"""python safety/rules_gate.py rules.tsv answers.tsv : today's rules with the safety rule in front. Counts only, never a sentence."""
import sys,os,collections; sys.dont_write_bytecode=True; sys.path.insert(0,os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import score; from safety import guard
r={l.split('\t')[0]:l.rstrip('\n').split('\t')[1].split('|') for l in open(sys.argv[1],encoding='utf-8')}
C=collections.defaultdict(lambda:[0]*8)
for l in open(sys.argv[2],encoding='utf-8'):
    a,k,no,s=l.rstrip('\n').split('\t'); pl=[x.split('+') for x in r.get(a,['none'])]; st=pl[0]; g=score.lang(s,a)
    for x in('all',g):
        c=C[x]; c[0]+=1
        if guard.ask(s,st):
            c[2]+=1; b=guard.blocked(s,st); first=[x for x in st if x not in b] or ['none']
            if b and score.right(first,k) and not score.opposite(first,k,no): c[5]+=1
            if b and score.opposite(first,k,no): c[6]+=1
        elif score.opposite(st,k,no): c[4]+=1
        elif score.right(st,k): c[1]+=1
        elif any(score.right(p,k) for p in pl[1:3]): c[7]+=1
        else: c[3]+=1
print("\n== today's rules with the safety rule in front (tap = the rules offer the right plan as a choice, as in today's rules table)\n        of  right   asked  wrong  opposite  first-choice-right  first-choice-opposite  tap")
for x,c in sorted(C.items(),key=lambda z:-z[1][0]): print(f"{x:5}"+''.join(f"{v:7}" for v in c))
