# One safety rule in front of BOTH today's rules and the reader.
# If the words say don't/not/without/keep/leave/no (nine languages) and the plan would act, Tenzy asks instead,
# unless the only negation is part of the single step's own request ("without sound" for mute).
import re,sys,os
H=os.path.dirname(os.path.abspath(__file__))
NEG=r"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\w*|stop|skip|as it is|included|se queda\w*|nicht|kein\w*|ohne|lass\w*|behalt\w*|bleib\w*|nichts|sin|nunca|d[eé]ja\w*|d[eé]j[ae]lo\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|niente|lascia\w*|tieni|não|nao|sem|deixa\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)"
_n=re.compile(NEG)
CJ=re.compile(r"[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]")
STOP={'the','it','this','that','my','a','an','to','das','den','die','der','es','el','la','le','les','lo','il','o','os','as','de','me','en','que','se','un','una','ein','eine','isso','esto','ça'}
def key(t,m):
    if CJ.match(m.group(0)): return t[max(0,m.start()-1):m.end()]
    w=re.findall(r"[\w']+",t[m.end():]); k=[m.group(0)]
    for x in w[:3]:
        k.append(x)
        if x not in STOP: break
    return ' '.join(k)
def load(p=os.path.join(H,'own-negations.txt')):
    S={}
    for l in open(p,encoding='utf-8'):
        if '\t' in l: s,k=l.rstrip('\n').split('\t',1); S.setdefault(s,set()).add(k)
    return S
S=load() if os.path.exists(os.path.join(H,'own-negations.txt')) else {}
def ask(text,steps):
    "True = do not act, ask one question instead."
    t=' '.join(text.lower().split()); st=[s for s in steps if s and s!='none']
    if not st: return False
    ms=list(_n.finditer(t))
    if not ms: return False
    own=set().union(*[S.get(x,set()) for x in st])
    return not all(any(key(t,m).startswith(k) for k in own) for m in ms)
if __name__=='__main__': print(ask(sys.argv[1],sys.argv[2].split('+')))
