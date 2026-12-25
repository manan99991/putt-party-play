# One safety rule in front of BOTH today's rules and the reader.
# If the words say don't/not/without/keep/leave/no (nine languages) and the plan would act, Tenzy asks instead,
# unless the only negation is part of the single step's own request ("without sound" for mute).
import re,sys,os
_WB=r"(?:(?<![\w\u0900-\u097f])(?=[\w\u0900-\u097f])|(?<=[\w\u0900-\u097f])(?![\w\u0900-\u097f]))"
def rx(p):
    "compile with word chars and edges that treat Hindi vowel signs as part of the word, as Kotlin and Swift do"
    o=[];i=0;inside=False
    while i<len(p):
        c=p[i]
        if c=='\\' and i+1<len(p):
            two=p[i:i+2]
            if two==r"\w" and not inside: o.append(r"[\w\u0900-\u097f]")
            elif two==r"\w" and inside: o.append(r"\w\u0900-\u097f")
            elif two==r"\b" and not inside: o.append(_WB)
            else: o.append(two)
            i+=2; continue
        if c=='[' and not inside: inside=True
        elif c==']' and inside: inside=False
        o.append(c); i+=1
    return re.compile(''.join(o))
H=os.path.dirname(os.path.abspath(__file__))
NEG=r"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\w*|stop|skip|as it is|included|se queda\w*|nicht|kein\w*|ohne|lass\w*|behalt\w*|bleib\w*|nichts|sin|nunca|d[eé]ja\w*|d[eé]j[ae]lo\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|niente|lascia\w*|tieni|não|nao|sem|deixa\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)"
_n=rx(NEG)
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
FT=[None,None,None,None]
FTSTEPS={'convertImage'}
def loadsame(p=os.path.join(H,'same.tsv')):
    same=None; top=[]; extra=[]
    for l in open(p,encoding='utf-8'):
        if l.startswith('#') or not l.strip(): continue
        f=l.rstrip('\n').split('\t')
        if f[0]=='same': same=rx(f[1])
        elif f[0]=='ftype:types': FT[0]=rx(f[1])
        elif f[0]=='ftype:convert': FT[1]=rx(f[1])
        elif f[0]=='ftype:keep': FT[2]=rx(f[1])
        elif f[0]=='ftype:hold': FT[3]=rx(f[1])
        elif f[0].startswith('same:'): extra.append((f[0][5:],rx(f[1])))
        else: top.append((f[0],set(f[1].split('|')),rx(f[2])))
    return same,top,extra
SAME,TOP,EXTRA=loadsame()
WIN=30
LIKE=rx(r"\b(?:same|mismo|misma|m[eê]me|stesso|stessa|mesmo|mesma|gleich\w*)(?:\s+\w+)?\s+(?:as|que|como|come|wie)\b")
def norm(x):
    x=x[:-1] if x.endswith('s') else x
    return 'jpg' if x in('jpeg','jpg') else ('tif' if x=='tiff' else x)
def keeptype(t,st):
    "a file-type change is planned, the words name a type but never ask for a different one"
    if not (FTSTEPS&set(st)) or FT[0] is None: return False
    ty={norm(m.group(0)) for m in FT[0].finditer(t)}
    if not ty: return False
    if len(ty)>=2: return False
    for m in FT[0].finditer(t):
        if FT[2] and FT[2].search(t[max(0,m.start()-30):m.end()+30]): return True
        if FT[3] and FT[3].search(clause(t,m,True)): return True
    return not FT[1].search(t)
def keepsame(t,st):
    if keeptype(t,st): return 'format'
    "a planned step would change something the words say must stay the same"
    for m in SAME.finditer(t):
        if LIKE.match(t,m.start()): continue
        w=t[max(0,m.start()-WIN):m.end()+WIN]
        for name,steps,rx in TOP:
            if steps&set(st) and rx.search(w): return name
    for name,ex in EXTRA:
        for m in ex.finditer(t):
            w=t[max(0,m.start()-WIN):m.end()+WIN]
            for n,steps,rx in TOP:
                if n==name and steps&set(st) and rx.search(w): return name
    return None
TW=re.compile(r"[\u3040-\u30ff\u4e00-\u9fff]+|[\w\u0900-\u097f]+")
def toks(s):
    o=[]
    for t in TW.findall(s):
        if CJ.match(t) and not re.match(r"[\u0900-\u097f]",t): o+=[t[i:i+2] for i in range(len(t)-1)] or [t]
        elif len(t)>=3: o.append(t[:5] if t.isascii() else t)
    return o
def loadwords(p=os.path.join(H,'step-words.txt')):
    W={}
    if os.path.exists(p):
        for l in open(p,encoding='utf-8'):
            a,b=l.rstrip('\n').split('\t'); W.setdefault(a,set()).add(b)
    return W
WORDS=loadwords()
IXSET={'translate','summarize','videoMute','videoAudio','videoTrim','stripLocation','shrinkImage','convertImage','videoCaptions','cutout','sticker','@collage','pdfLock','videoShrink','videoRotate','videoSpeed','enhance','artFilter','watermark','hideSensitive','>email','>whatsapp','photoPdf','readAloud','speechText'}
CUT=rx(r"[,，、。;；!?！？:]|\b(?:then|and then|after that|also|but|and|luego|después|pero|y|depois|mas|e|ensuite|puis|mais|et|dann|danach|aber|und|poi|quindi|ma|phir|aur|lekin|par)\b|そして|それから|でも|然后|但是|但|再|फिर|और|लेकिन")
BACK=rx(r"(?:[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]|\bmat\b|\bnahi\w*|\brehne\b|\bkeep|\bleave|\bstay|bleib|lass|behalt|garde|d[eé]j|lascia|deixa|mant[eé]|reste|resta|fica|queda|stays?\b|remain|sigue|continua|tal cual|tel quel|as it is|as is)")
def clause(t,m,back):
    bs=[0]+[x.end() for x in CUT.finditer(t)]+[len(t)]; ee=[x.start() for x in CUT.finditer(t)]+[len(t)]
    a=max(b for b in bs if b<=m.start()); z=min(e for e in ee if e>=m.end())
    return (t[a:m.start()] if back else '')+' '+t[m.end():z]
def hit(a,b):
    if a==b: return True
    n=min(len(a),len(b))
    return n>=4 and a.isascii() and b.isascii() and a[:n]==b[:n]
MORE=rx(r"^\s*(?:\S+\s+){0,4}?(?:mais|m[aá]s|plus|pi[uù]|more|mehr|zyada|z[iy]ada)\b")
LOSS=rx(r"\b(?:without (?:losing|any loss)|sin perder|sans perdre|senza perdere|sem perder|ohne (?:\w+ )?(?:verlust|zu verlieren)|bina (?:quality )?kharab)")
def harmless(t,m):
    "a negation that is not forbidding anything: 'deixa mais lento' (make it slower), 'without losing quality'"
    if MORE.match(t[m.end():]) and re.match(r"d[eé]ix|d[eé]j|laiss|lasci",m.group(0)): return True
    return bool(LOSS.match(t,m.start()))
def absent(t,m,st):
    "the negation's clause talks only about something the plan does not do ('don't translate it' while writing out a recording)"
    w=clause(t,m,bool(BACK.search(m.group(0))))
    if not any(rx.search(w) and not (ss&set(st)) for n,ss,rx in TOP) or any(rx.search(w) and (ss&set(st)) for n,ss,rx in TOP): return False
    near=set(toks(w))
    return not any(any(hit(a,b) for a in near for b in WORDS.get(x,())) for x in st)
def blocked(text,steps):
    "the planned steps the words forbid (for the question page's first choice: the plan without them)"
    t=' '.join(text.lower().split()); st=[s for s in steps if s and s!='none']; out=[]
    if keeptype(t,st): out+=[x for x in st if x in FTSTEPS]
    hits=[(m,None,None) for m in SAME.finditer(t) if not LIKE.match(t,m.start())]
    hits+=[(m,None,name) for name,ex in EXTRA for m in ex.finditer(t)]
    own=set().union(*[S.get(x,set()) for x in st]) if st else set()
    hits+=[(m,bool(BACK.search(m.group(0))),None) for m in _n.finditer(t) if not harmless(t,m) and not any(key(t,m).startswith(k) for k in own)]
    twotypes=FT[0] is not None and len({norm(x.group(0)) for x in FT[0].finditer(t)})>=2
    for m,back,only in hits:
        w=clause(t,m,True if back is None else (back or bool(BACK.search(m.group(0)))))
        near=set(toks(w))
        for n,ss,rx in TOP:
            if n=='format' and twotypes: continue
            if (only is None or n==only) and rx.search(w): out.extend(x for x in st if x in ss and x not in out)
        if back is None: continue
        for x in st:
            if x in FTSTEPS and twotypes: continue
            if x not in out and any(hit(a,b) for a in near for b in WORDS.get(x,())): out.append(x)
    return out
def ask(text,steps):
    "True = do not act, ask one question instead."
    t=' '.join(text.lower().split()); st=[s for s in steps if s and s!='none']
    if not st: return False
    if keepsame(t,st): return True
    ms=[m for m in _n.finditer(t) if not harmless(t,m) and not absent(t,m,st)]
    if not ms: return False
    own=set().union(*[S.get(x,set()) for x in st])
    return not all(any(key(t,m).startswith(k) for k in own) for m in ms)
if __name__=='__main__': print(ask(sys.argv[1],sys.argv[2].split('+')))
