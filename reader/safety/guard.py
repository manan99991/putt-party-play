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
NEG=r"(?:\b(?:don'?t|do not|dont|not|never|no|without|keep|leave|stay\w*|stop|skip|as it is|included|se queda\w*|nicht|kein\w*|ohne|lass\w*|lasci\w*|tener\w*|tenga\w*|didn'?t|did not|wouldn'?t|refrain\w*|hands off|forget about|hold off|spare|avoid\w*|inutile|inutil|not a fan|left alone|let (?:it|them|the \w+) be|keinesfalls|auf keinen fall|niemals|by no means|under no circumstances|de ninguna manera|en ning[uú]n caso|en aucun cas|in nessun caso|de jeito nenhum|de forma alguma|kabhi nahi|evit\w*|[ée]vit\w*|ni se te ocurra|ni se le ocurra|guai a|behalt\w*|bleib\w*|nichts|sin|nunca|d[eé]ja\w*|d[eé]j[ae]lo\w*|se vean|toda la duraci[oó]n|tutta la durata|dura[cç][aã]o toda|poora|rakh\w*|tout le texte|tutto il testo|si devono vedere|doit voir|aparecer|dikhn\w*|sichtbar|visible|visibili|entero|entier|intero|inteiro|mant[eé]n\w*|ne|pas|sans|jamais|laisse\w*|garde\w*|non|senza|mai|niente|lascia\w*|tieni|não|nao|sem|deixa\w*|mant[eé]m|mat|bina|rehne|nahi|nahin|as is|tel quel)\b|मत|नहीं|बिना|रहने|रखो|ないで|せず|なし|いらない|なくていい|なくても|なくて大丈夫|ないように|やめて|じゃなく|ではなく|変えず|まま|残|そのまま|不要|别|不用|保留|留着|无需|没有|全文|見えるように|看到|じゃなくて|रखो)"
_n=rx(NEG)
CJ=re.compile(r"[\u0900-\u097f\u3040-\u30ff\u4e00-\u9fff]")
STOP={'the','it','this','that','my','a','an','to','das','den','die','der','es','el','la','le','les','lo','il','o','os','as','de','me','en','que','se','un','una','ein','eine','isso','esto','ça'}
DEV=re.compile(r"[\u0900-\u097f]")
def key(t,m):
    if DEV.match(m.group(0)):
        b=t[:m.start()].split(); return ((b[-1]+' ') if b else '')+m.group(0)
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
MAINBLOCK=[None]
PARTIAL=[None]; SCOPED=set()
KINDS=[]
REMOVE={}
REVERSE={}
WITHOUT=re.compile(r"without|sin\b|sans|senza|sem\b|ohne|bina|kein(?:e[nmrs]?)?\b")
FTSTEPS={'convertImage'}
def loadsame(p=os.path.join(H,'same.tsv')):
    same=None; top=[]; extra=[]
    for l in open(p,encoding='utf-8'):
        if l.startswith('#') or not l.strip(): continue
        f=l.rstrip('\n').split('\t')
        if f[0]=='same': same=rx(f[1])
        elif f[0]=='mainonly': MAINBLOCK[0]=rx(f[1])
        elif f[0]=='partial': PARTIAL[0]=rx(f[1])
        elif f[0]=='scoped': SCOPED.update(f[1].split('|'))
        elif f[0]=='ftype:types': FT[0]=rx(f[1])
        elif f[0]=='ftype:convert': FT[1]=rx(f[1])
        elif f[0]=='ftype:keep': FT[2]=rx(f[1])
        elif f[0]=='ftype:hold': FT[3]=rx(f[1])
        elif f[0].startswith('reverse:'): REVERSE[f[0][8:]]=rx(f[1])
        elif f[0].startswith('remove:'): REMOVE[f[0][7:]]=set(f[1].split('|'))
        elif f[0].startswith('kind:'): KINDS.append((f[0][5:],set(f[1].split('|')),rx(f[2])))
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
GONE=rx(r"\b(?:taken out|take out|out|off|remov\w*|strip\w*|delet\w*|erase\w*|wipe\w*|gone|quita\w*|quitad[ao]|elimina\w*|borra\w*|enl[eè]v\w*|supprim\w*|retir\w*|togli\w*|rimuov\w*|cancella\w*|tira\w*|remov\w*|apag\w*|entfern\w*|l[oö]sch\w*|weg|hata\w*|nikal\w*)\b|消|削除|取って|删|去掉|हटा")
def reverse(t,st):
    "a planned step that does the opposite of what the words ask ('take the password off' with a lock step)"
    return [x for x in st if x in REVERSE and REVERSE[x].search(t)]
def keepsame(t,st):
    if reverse(t,st): return 'reverse'
    if keeptype(t,st): return 'format'
    "a planned step would change something the words say must stay the same"
    for m in SAME.finditer(t):
        if LIKE.match(t,m.start()): continue
        w=t[max(0,m.start()-WIN):m.end()+WIN]
        for name,steps,rx in TOP:
            if steps&set(st) and rx.search(w): return name
    for name,ex in EXTRA:
        for m in ex.finditer(t):
            if GONE.search(clause(t,m,True)): continue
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
ONLY=rx(r"\b(?:keep|leave|deja|laisse|lascia|deixa|behalte|lass|rakh\w*|garde|tieni|mant[eé]n)\s+(?:\w+\s+)?(?:only|just|solo|s[oó]lo|seulement|uniquement|nur|soltanto|apenas|s[oó]|sirf|bas)\b|\b(?:only|just|solo|s[oó]lo|seulement|nur|soltanto|apenas|sirf|bas)\b.{0,60}\b(?:keep|deja|garde|tieni|behalt\w*|mant[eé]n|deixa|rakh\w*)\b")
ORIG=rx(r"\b(?:keep|save|leave|deja|guarda|garde|conserve|tieni|mant[eé]n|behalte|rakh\w*)\s+(?:the\s+|my\s+|los\s+|las\s+|les\s+|gli\s+|os\s+|as\s+|die\s+)?(?:originals?|original files?|copies|copy|backups?|originales|originaux|originali|originais|originale)\b")
OPENW=rx(r"\b(?:open|access|see|read|view|abrir|abra|ouvrir|aprire|abrir|öffnen|khol\w*)\w*\s+(?:it\s+|lo\s+|la\s+|le\s+|es\s+)?$")
SEL=rx(r"\b(?:keep|leave|save|deja|d[eé]jame|qu[eé]date con|conserva|garde|gardez|tieni|mantieni|mant[eé]m|mant[eé]n|behalte|behalt|rakh\w*)\s+(?:only\s+|just\s+|solo\s+|seulement\s+|nur\s+)?(?:the\s+|los\s+|las\s+|les\s+|i\s+|le\s+|gli\s+|os\s+|as\s+|die\s+|den\s+)?(?:\w+\s+)?(?:first|last|top|bottom|middle|final|opening|primer\w*|[uú]ltim\w*|premi[eè]r\w*|derni[eè]r\w*|prim[aeio]\b|ersten?|letzten?|\d+)")
MAKEK=rx(r"\b(?:keep|maintain|mant[eé]n|lleva|tiens|tieni|f[uü]hre|rakh\w*)\s+(?:a|an|un|una|une|ein|eine|mein\w*|my|track|record|list|log|diary|tally|ek)\b")
ELSE=rx(r"\b(?:anything else|nothing else|everything else|else|todo lo dem[aá]s|tout le reste|tutto il resto|todo o resto|alles andere|nada m[aá]s|lo dem[aá]s|rien d'autre|le reste|nient'altro|il resto|nada mais|o resto|nichts anderes|sonst nichts|den rest|aur kuch|baaki kuch)\b|他は|ほかは|其他")
BLUR=rx(r"\b(?:without|sin|sans|senza|sem|ohne|bina)\s+(?:\w+\s+){0,3}?(?:blurr?y|blurred|pixelated|grainy|worse|losing|borros\w*|pixelad\w*|flou\w*|sfocat\w*|unscharf|verschwommen|dhundhl\w*)")
LOCKF=rx(r"\b(?:no|sin|sans|senza|sem|kein\w*|without)\s+(?:copying|copy|copies|printing|print|editing|edits|changes|copiar|copia|imprimir|impresi[oó]n|editar|copie|impression|modification|copiare|stampa|modifiche|copiar|impress[aã]o|kopieren|drucken|bearbeiten)\b")
def harmless(t,m):
    "a negation that is not forbidding anything: 'deixa mais lento' (make it slower), 'without losing quality', 'keep only pages 3-5', 'keep the originals'"
    if MORE.match(t[m.end():]) and re.match(r"d[eé]ix|d[eé]j|laiss|lasci",m.group(0)): return True
    if ONLY.search(t) and re.match(r"keep|leave|deja|laiss|lasci|deix|behalt|lass|rakh|garde|tieni|mant",m.group(0)): return True
    if ORIG.match(t,m.start()): return True
    if SEL.match(t,m.start()) or MAKEK.match(t,m.start()): return True   # 'keep the first 3 pages' (trim/pick), 'keep a log' (make)
    if ELSE.search(clause(t,m,False)): return True                     # "don't change anything else": do only what was asked
    if BLUR.match(t,m.start()): return True                            # 'without making it blurry': a quality wish
    if LOCKF.match(t,m.start()): return True                           # 'no copying': what a lock does
    if OPENW.search(t[max(0,m.start()-40):m.start()]) and re.match(r"without|sin|sans|senza|sem|ohne|bina",m.group(0)): return True
    return bool(LOSS.match(t,m.start()))
def weigh(w,st):
    "how strongly the clause talks about planned steps (p) and about steps not in the plan (u); a word shared by k steps counts 1/k"
    near=set(toks(w)); hits={x:[a for a in near if any(hit(a,b) for b in W)] for x,W in WORDS.items()}
    k={}
    for x,As in hits.items():
        for a in As: k[a]=k.get(a,0)+1
    p=u=0.0; ux=None
    for x in st:
        if x not in hits: p=max(p,sum(1 for nm,ss,r in TOP if x in ss and r.search(w)))
    for x,As in hits.items():
        n=sum(1.0/k[a] for a in As)
        if x in st: p=max(p,n+sum(1 for nm,ss,r in TOP if x in ss and r.search(w)))
        elif n>u: u=n; ux=x
    return p,u,ux
MEDIA={'video','vidéo','vídeo','vidéo','photo','foto','fotos','image','imagen','immag','clip','clips','pictu','pic','file','files','pdf','docum','audio','動画','写真','视频','照片'}
def absent(t,m,st):
    "the negation's clause talks more about something the plan does not do ('not aloud' while translating). A tie counts as about the plan, so it asks."
    w=clause(t,m,bool(BACK.search(m.group(0)))); wk=None
    if DEV.match(m.group(0)) or re.match(r"mat\b|nahi|nahin|rehne|rakh|bina|rahe",m.group(0)):
        bs=[0]+[x.end() for x in CUT.finditer(t)]; a=max(b for b in bs if b<=m.start())
        w=' '.join(t[a:m.start()].split()[-3:])+' '+clause(t,m,False)   # Hindi puts the thing just before the 'not'
        wk=' '.join(clause(t,m,False).split()[:2]) if re.match(r"bina|बिना",m.group(0)) else ' '.join(t[a:m.start()].split()[-1:])+' '+' '.join(clause(t,m,False).split()[:1])
    elif m.group(0).isascii() and not re.match(r"mat\b|nahi|nahin|rehne|rakh|bina|rahe",m.group(0)) and toks(clause(t,m,False)): w=clause(t,m,False)   # 'keep the light': what follows is what it is about
    if wk is None and CJ.match(m.group(0)): wk=t[max(0,m.start()-4):m.start()]   # Japanese and Chinese: the thing is just before the 'not'
    if wk is None: wk=' '.join(clause(t,m,False).split()[:3]) if m.group(0).isascii() else w
    if FT[0] is not None and len({norm(x.group(0)) for x in FT[0].finditer(t)})>=2 and FT[0].search(w): return True
    if WITHOUT.match(m.group(0)):
        f=' '.join((clause(t,m,False) if m.group(0).isascii() else w).split()[:3])
        g0=re.sub(r"^(?:the|my|any|its|their|la|le|les|el|los|las|il|lo|gli|o|a|os|as|der|die|das|den|dem|du|de|del|des|sua|su|son|sa|ses|seu|sua)\s+","",f)
        if any(REMOVE.get(nm,set())&set(st) and r.match(g0) for nm,ss,r in TOP): return True   # 'pictures without gps': the request to remove it ('without touching the sound' is not)
    bs=[0]+[x.end() for x in CUT.finditer(t)]; es=[x.start() for x in CUT.finditer(t)]+[len(t)]
    a0=max(b for b in bs if b<=m.start()); z0=min(e for e in es if e>=m.end())
    rest=t[:a0]+' '+t[z0:]
    if rest.strip():
        near=set(toks(rest)); k={}
        for x,W in WORDS.items():
            for a in near:
                if any(hit(a,b) for b in W): k[a]=k.get(a,0)+1
        for x in st:
            strong=[a for a in near if a not in MEDIA and k.get(a,0) and k[a]<=5 and any(hit(a,b) for b in WORDS.get(x,()))]
            if strong and any(x in ss and r.search(w) for nm,ss,r in TOP) and re.match(r"leave|keep|lass|deja|laisse|lascia|deixa|garde|mant|rakh|behalt",m.group(0)):
                return True   # 'hide the text but leave the faces alone': the same step on something else, the negation only narrows it
    p,u,ux=weigh(w,st)
    tp=[ss for nm,ss,r in TOP if r.search(w)]
    known=all(any(x in ss for nm,ss,r in TOP) for x in st)
    if tp and known and p<=0.5 and not any(ss&set(st) for ss in tp): return True   # 'keep the sound' while trimming: the plan never touches the sound
    ks=[(n,ss) for n,ss,r in KINDS if r.search(wk)]
    if ks and (p<0.25 or re.match(r"じゃなく|ではなく",m.group(0))) and all(not (ss&set(st)) for n,ss in ks) and not any(r.search(w) and (ss&set(st)) for nm,ss,r in TOP): return True   # 'not a video' while making a pdf
    if any(ux in ss and set(st)&ss for nm,ss,r in TOP): return False   # a sibling of a planned step (videoShrink vs pdfShrink): about the plan
    return u>=1 and p<=0.5
def blocked(text,steps):
    "the planned steps the words forbid (for the question page's first choice: the plan without them)"
    t=' '.join(text.lower().split()); st=[s for s in steps if s and s!='none']; out=[]
    if keeptype(t,st): out+=[x for x in st if x in FTSTEPS]
    out+=[x for x in reverse(t,st) if x not in out]
    hits=[(m,None,None) for m in SAME.finditer(t) if not LIKE.match(t,m.start())]
    hits+=[(m,None,name) for name,ex in EXTRA for m in ex.finditer(t) if not GONE.search(clause(t,m,True))]
    own=set().union(*[S.get(x,set()) for x in st]) if st else set()
    hits+=[(m,bool(BACK.search(m.group(0))),None) for m in _n.finditer(t) if not harmless(t,m) and not absent(t,m,st) and not any(key(t,m).startswith(k) for k in own)]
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
def quiet(text,steps):
    "no 'not / keep / without' word, no keep-the-same, no reverse, no file-type keep at all: nothing for the safety rule to weigh"
    t=' '.join(text.lower().split()); st=[x for x in steps if x and x!='none']
    return not ((PARTIAL[0] is not None and PARTIAL[0].search(t)) or _n.search(t) or SAME.search(t) or reverse(t,st) or keeptype(t,st) or any(ex.search(t) for n,ex in EXTRA))
def touches(text,steps):
    "a not / keep / without word is there and its clause mentions a topic or the words of a planned step: then a suggestion is never highlighted"
    t=' '.join(text.lower().split()); st=[x for x in steps if x and x!='none']
    if reverse(t,st) or keeptype(t,st): return True
    ms=list(_n.finditer(t))+list(SAME.finditer(t))+[m for n,ex in EXTRA for m in ex.finditer(t)]
    if not ms: return False
    if any(r.search(t) and ss&set(st) for nm,ss,r in TOP): return True   # the whole sentence: a keep in one clause may point at the thing named in the next
    near=set(toks(t))
    return any(a not in MEDIA and any(hit(a,b) for b in WORDS.get(x,())) for x in st for a in near)
def partial(t,st):
    "the words limit a step to a part or a condition and no planned step picks a part itself: running the whole step would overdo it"
    return PARTIAL[0] is not None and bool(PARTIAL[0].search(t)) and not (SCOPED&set(st))
def ask(text,steps):
    "True = do not act, ask one question instead."
    t=' '.join(text.lower().split()); st=[s for s in steps if s and s!='none']
    if not st: return False
    if keepsame(t,st): return True
    if partial(t,st): return True
    ms=[m for m in _n.finditer(t) if not harmless(t,m) and not absent(t,m,st)]
    if not ms: return False
    own=set().union(*[S.get(x,set()) for x in st])
    return not all(any(key(t,m).startswith(k) for k in own) for m in ms)
if __name__=='__main__': print(ask(sys.argv[1],sys.argv[2].split('+')))
