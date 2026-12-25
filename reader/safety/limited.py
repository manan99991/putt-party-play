"""What the learned check says is limited: the reader's own must-not scores per step (and their siblings in the topic map).
When the learned check fires but the word lists are silent, Tenzy asks only if one of those steps is in the plan."""
import os,sys,numpy as np; sys.dont_write_bytecode=True; H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
import gen; from safety import guard
HOT=-4.0   # a step counts as limited when its must-not score is above this
SIB={}
for nm,ss,r in guard.TOP:
    for x in ss: SIB.setdefault(x,set()).update(ss)
def limited(off,steps,hot=HOT):
    h={gen.ITEMS[k] for k in np.where(np.asarray(off)>hot)[0]}
    h=set().union(*[SIB.get(x,{x}) for x in h]) if h else set()
    return sorted(h&set(steps))
