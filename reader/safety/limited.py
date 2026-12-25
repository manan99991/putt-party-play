"""What the learned check says is limited: the reader's own must-not scores per step (and their siblings in the topic map).
When the learned check fires but the word lists are silent, Tenzy asks only if one of those steps is in the plan."""
import os,sys,numpy as np; sys.dont_write_bytecode=True; H=os.path.dirname(os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0,H)
import gen; from safety import guard
HOT=-4.0
SURE=-4.0  # when the learned check fires but no step's must-not score reaches this, the reader can't say what is limited
SIB={}
for nm,ss,r in guard.TOP:
    for x in ss: SIB.setdefault(x,set()).update(ss)
def mainonly(text,steps):
    "the words are quiet and every topic they name is what the main (first) step does ('convert the heic to jpg' -> format): the request, not a limit"
    st=[x for x in steps if x and x!='none']
    t=' '.join(text.lower().split())
    if not st or not guard.quiet(text,st) or guard.MAINBLOCK[0] is None or guard.MAINBLOCK[0].search(t): return False   # any qualifier, number or second clause: maybe a limit, so not the plain request
    w=[ss for nm,ss,r in guard.TOP if r.search(t)]
    return bool(w) and all(st[0] in ss for ss in w)
def limited(off,steps,hot=HOT,text=None):
    if text is not None and mainonly(text,steps): return []
    if float(np.max(off))<SURE:
        # the reader can't name it: the topics the sentence mentions name it instead; with none, treat the whole plan as touched
        if text is not None:
            t=' '.join(text.lower().split()); tp=[ss for nm,ss,r in guard.TOP if r.search(t)]
            if tp: return sorted(set(steps)&set().union(*tp))
        return sorted(set(steps))
    h={gen.ITEMS[k] for k in np.where(np.asarray(off)>hot)[0]}
    h=set().union(*[SIB.get(x,{x}) for x in h]) if h else set()
    return sorted(h&set(steps))
