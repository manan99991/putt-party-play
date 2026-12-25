"""For every step: a "don't / not / without / keep / leave / no" (nine languages) near that step's own words means ask, never act.
A step's words come from its own phrases; pairs that are part of the step itself ("without sound" is how mute is said) don't count."""
import re,collections,gen
NEG=r"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay|nicht|kein\w*|ohne|lass\w*|behalt\w*|no|sin|nunca|deja\w*|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|lascia\w*|tieni|não|nao|sem|nunca|deixa\w*|mant[eé]m|mat|bina|rehne|bleib\w*|soll\w* bleiben|nichts|vean|se vea\w*|en su|so wie|as is|como est\w*|tel quel|com[oe] est\w*)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|残|そのまま|不要|别|不用|保留|留着|无需)"
W=re.compile(r"[\u3040-\u30ff\u4e00-\u9fff]+|[\w\u0900-\u097f]+")
CJ=re.compile(r"[\u3040-\u30ff\u4e00-\u9fff]")
def stem(t): return t[:5] if t.isascii() else t
def toks(s):
    o=[]
    for t in W.findall(re.sub(r'\{\w+\}',' ',s.lower())):
        if CJ.match(t): o+=[t[i:i+n] for n in(2,) for i in range(len(t)-n+1)] or [t]
        elif len(t)>=3: o.append(stem(t))
    return o
_neg=re.compile(NEG)
def build():
    neg=collections.defaultdict(set); own=collections.defaultdict(set); seen=collections.defaultdict(set); selfneg=collections.defaultdict(set)
    for g in gen.LANGS:
        for i in gen.ITEMS:
            ps=list(gen.BANK[g].get(i,[]))+[gen.opts(p) for p in gen.GRAM[g].get(i,[]) for _ in range(3)]
            for p in ps:
                low=p.lower(); ts=set(toks(low))-{stem(x) for x in 'this that the my photo video pdf text picture foto image clip file please make turn put want need into from with your some'.split()}
                for t in ts: own[i].add(t); seen[t].add(i)
                for m in _neg.finditer(low):
                    for t in set(toks(low[max(0,m.start()-28):m.end()+28])): selfneg[i].add((m.group(0)[:4],t))
    for g in gen.LANGS:
        for i,ws in gen.L[g]['neg'].items():
            for w in ws: neg[i].update(set(toks(w))-{stem(x) for x in 'keep leave dont don without stay sollen soll bleiben'.split()})
        for x in gen.CONTRAST:
            if x[0]==g: [neg[x[2]].update(set(toks(gen.opts(x[3])))) for _ in range(3)]
    key={i:{t for t in own[i] if len(seen[t])<=9 and not _neg.fullmatch(t)} for i in own}
    return key,selfneg,neg,seen
KEY,SELF,NEGW,SEEN=build()
CUT=re.compile(r"[,，、。;；!?！？:]|\b(?:then|and then|after that|also|luego|después|depois|ensuite|puis|dann|danach|poi|quindi|phir|aur)\b|そして|それから|然后|再|फिर|और")
FINAL=re.compile(r"ないで|せず|なし|いらない|残|そのまま|मत|नहीं|रहने|रखो|\bmat\b|\brehne\b|bleib|lass|behalt|garde|deja\w*|lascia|deixa|keep|leave")
def against(text,steps):
    t=text.lower(); bs=[0]+[m.end() for m in CUT.finditer(t)]+[len(t)]
    for m in _neg.finditer(t):
        a=max(b for b in bs if b<=m.start()); z=min(b for b in bs if b>=m.end())
        back=t[max(a,m.start()-28):m.start()] if FINAL.search(m.group(0)) or re.match(r"[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]",m.group(0)) else ''
        win=back+' '+t[m.end():min(z,m.end()+28)]; near=set(toks(win))
        for s in steps:
            if s in('none',) or s[0]=='>': continue
            hit={k for k in KEY.get(s,set())&near if (m.group(0)[:4],k) not in SELF.get(s,set())} | {k for k in NEGW.get(s,set())&near if (m.group(0)[:4],k) not in SELF.get(s,set()) and len(SEEN.get(k,()))<=25}
            if hit: return s
    return None
