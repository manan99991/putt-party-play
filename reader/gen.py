"""Makes the training sentences for Tenzy's own reader from the phrase banks. Made-up sentences only."""
import re,json,random,sys,hashlib,os
D=os.path.join(os.path.dirname(os.path.abspath(__file__)),'data'); sys.path.insert(0,D)
from langs_b import L,BYFILE
APP=json.load(open(D+'/app.json'))
LANGS=['en','de','es','fr','hi','it','ja','pt','zh']; NOSPACE={'ja','zh'}
TAGS=['O','size','sec','time','lang','pg','n','spd','w','dim','f','pw','num','plat','country','who']
SLOTTAG={'time2':'time'}; NOUN={'p':'photo','pp':'photos','v':'video','a':'audio','d':'pdf','t':'text','l':'link'}
WANT=['do','open','build','find','ask','unclear']; START=['photo','photos','video','audio','pdf','text','link','none']
KINDS=['photo','screenshot','video','audio','pdf','text','link','contact','sheet','word','zip','other']
MARKS="""receipt restaurant-bill bill invoice statement expense-sheet table form contract letter id business-card menu poster ticket medicine-label food-label price-tag parking-sign whiteboard handwriting list timetable map address book-page homework recipe cv slides writing
chat email scam-like error code qr person animal plant food product place object plain-photo speech song screen-recording vertical long typed-pdf scanned-pdf locked-pdf phone web-link tracking-number event question message same-kind same-paper mixed unsure none""".split()
def bank(g):
    out={}; cur=None
    for line in open(f'{D}/{g}.txt'):
        line=line.strip()
        if not line: continue
        m=re.match(r'^\[(.*)\]$',line)
        if m: cur=m.group(1); out.setdefault(cur,[])
        else: out[cur]+=[x.strip() for x in line.split(' / ') if x.strip()]
    return out
BANK={g:bank(g) for g in LANGS}
if os.path.exists(D+'/more.txt'):                                       # second round: "de|item|phrase"
    for l in open(D+'/more.txt'):
        p=l.rstrip('\n').split('|')
        if len(p)==3: BANK[p[0]].setdefault(p[1],[]).append(p[2])
ITEMS=[]
SETS=[l.rstrip('\n').split('\t') for l in open(D+'/sets1-9.tsv')]
_w=lambda s:set(re.findall(r'\w+',s.lower()))
_sets=[_w(x[3]) for x in SETS]
def near(p):                                                                  # too close to a sentence we're scored on: not trained on
    a=_w(re.sub(r'\{\w+\}','',p)); return len(a)>2 and any(len(a&b)/len(a|b)>=.6 for b in _sets)
DROPPED=0
for g in LANGS:
    for i,ps in BANK[g].items():
        k=[p for p in ps if not near(p)]; DROPPED+=len(ps)-len(k); BANK[g][i]=k
APP['said']={i:[q for q in qs if not near(q)] for i,qs in APP['said'].items()}
for g in LANGS:
    for i in BANK[g]:
        if i not in ITEMS: ITEMS.append(i)
HOME={'translate':['translate'],'readAloud':['lens'],'sticker':['sticker'],'meme':['meme'],'emojiFaces':['faceemoji'],'hideSensitive':['scrubber'],'stripLocation':['scrubber'],'scamCheck':['safety'],'cleanLinks':['safety'],
 'makeQr':['codes'],'readCode':['codes'],'wifiQr':['codes','share'],'contactQr':['codes'],'businessCard':['cards'],'priceCompare':['pricecheck'],'identify':['identify'],'describe':['identify','seeread'],'postTo':['post'],'voiceChange':['soundboard'],
 'videoShrink':['fitit','video'],'shrinkImage':['fitit','shrinkphotos'],'pdfShrink':['fitit'],'convertImage':['converter'],'speechText':['voice'],'pullReceipt':['receipts'],'expenseRow':['receipts'],'addToList':['receipts'],'returnBy':['receipts'],
 'cutout':['media'],'enhance':['media'],'resizePhoto':['media'],'passportPhoto':['media'],'artFilter':['media'],'watermark':['meme'],'emojiMosaic':['media'],'stamp':['pdfsign'],'pdfLock':['pdfprotect'],'pdfPages':['pdfpages'],'pdfText':['pdfconvert'],
 'photoPdf':['docs'],'textPdf':['docs'],'rewrite':['textstudio'],'summarize':['textstudio'],'calendarEvent':['sorted'],'actionItems':['planner'],'cleanText':['texttools'],'pullDetails':['texttools'],'makeTable':['scancsv'],'chatLink':['contacts'],
 'readText':['docs','lens'],'pageText':['lens'],'videoStill':['video'],'videoMute':['video'],'videoAudio':['audioconvert','video'],'videoTrim':['video'],'videoGif':['gifmaker'],'videoRotate':['video'],'videoVertical':['post','video'],'videoCaptions':['video'],
 'videoSpeed':['video'],'videoLoop':['gifmaker'],'videoCelebrate':['videofx']}
_known={h for v in HOME.values() for h in v}|{i[1:] for i in ITEMS if i[0]=='@'}|{'shrinkvideos','shrinkphotos','speechnotes','scansort','audiostudio','autoruns'}
for i,qs in APP['said'].items():                                              # tools that are nowhere else in the banks
    if i not in _known and qs: BANK['en']['@'+i]=qs; ITEMS.append('@'+i)
ROUTES=sorted(set(APP['tools'])|set(APP['said'])|{i[1:] for i in ITEMS if i[0]=='@'}); ROUTES=[r for r in ROUTES if r!='autoruns']
IX={x:i for i,x in enumerate(ITEMS)}; RX={x:i for i,x in enumerate(ROUTES)}
def homes(i): return [i[1:]] if i[0]=='@' else HOME.get(i,[])
KIND={'IMAGE':'photo','TEXT':'text','VIDEO':'video','AUDIO':'audio','PDF':'pdf','PHOTO_FILE':'photo','GIF':'none'}
def b_kind(x): return KIND.get(x,'none')
TAKES={i:b_kind(b['takes']) for i,b in APP['blocks'].items()}; GIVES={i:b_kind(b['gives']) for i,b in APP['blocks'].items()}
for i in ('pullReceipt','expenseRow','addToList','returnBy','businessCard','wifiQr','priceCompare'): TAKES[i]='photo'
TAKES['pageText']='link'; TAKES['cleanLinks']='link'
R=dict(photo='media scancsv receipts vault planner seeread menu scenes identify parksign fixit billsplit sorted cards scrubber meme sticker faceemoji',photos='gifmaker collage stitch animate comicstrip',video='video videofx trailer beatreel post funny shrinkvideos',
 audio='audioedit audiomix audioclean audioconvert audiocompress audiotags ringtone meetingnotes soundboard speechnotes',pdf='pdfsign pdfconvert pdfpages pdfform pdfprotect pdfredact pdfannotate pdfsearchable docs',text='textstudio texttools terms translate')
for k,v in R.items():
    for r in v.split(): TAKES['@'+r]=k
GIVES.update({'@media':'photo','@video':'video','@videofx':'video','@trailer':'video','@animate':'video','@audioedit':'audio','@audioclean':'audio','@audiomix':'audio','@audioconvert':'audio','@audiocompress':'audio','@pdfsign':'pdf','@pdfpages':'pdf','@pdfform':'pdf','@pdfprotect':'pdf','@pdfredact':'pdf','@docs':'pdf','@textstudio':'text','@texttools':'text','@collage':'photo','@stitch':'photo','@pdfconvert':'photo','@pdfannotate':'pdf'})
MARKOF={'@medicine':'medicine-label','pullReceipt':'receipt','expenseRow':'receipt','addToList':'receipt','returnBy':'receipt','@receipts':'receipt','@billsplit':'restaurant-bill','businessCard':'business-card','calendarEvent':'poster letter ticket','@menu':'menu','@terms':'contract',
 '@scancsv':'table expense-sheet timetable','makeTable':'table list','passportPhoto':'person','identify':'animal plant object','cutout':'person product animal','hideSensitive':'person chat id','emojiFaces':'person','stamp':'form contract','@pdfform':'form','@pdfsign':'contract','scamCheck':'chat scam-like email',
 'wifiQr':'writing','readCode':'qr','priceCompare':'price-tag product','@sorted':'bill invoice','@parksign':'parking-sign','@planner':'whiteboard list','actionItems':'whiteboard handwriting letter','readText':'handwriting book-page letter recipe writing','translate':'letter menu writing','speechText':'speech','@meetingnotes':'speech',
 '@ringtone':'song','watermark':'id','@seeread':'medicine-label food-label','@fixit':'error object','summarize':'letter book-page long','sticker':'animal person','@comicstrip':'person','enhance':'person place food','@stitch':'chat','voiceChange':'speech','@textstudio':'message question'}
KMARK={'photo':'person animal plant food product place object plain-photo receipt letter writing menu poster form'.split(),'video':'vertical long screen-recording none'.split(),'audio':'speech song long'.split(),'pdf':'typed-pdf scanned-pdf form contract invoice letter'.split(),'text':'phone web-link event question message none'.split(),'link':['none']}
def opts(p):
    """One of the ways a pattern can be said: (a|b|) picks one, also inside another."""
    while True:
        m=re.search(r'\(([^()]*\|[^()]*)\)',p)
        if not m: return re.sub(r' +',' ',p).strip()
        p=p[:m.start()]+r.choice(m.group(1).split('|'))+p[m.end():]
GRAM={g:{} for g in LANGS}
for l in open(D+'/grammar.txt'):
    if l[0]=='#' or l.count('|')<2: continue
    g,i,p=l.rstrip('\n').split('|',2); assert i in IX,l; GRAM[g].setdefault(i,[]).append(p)
THINK=[l.rstrip('\n').split('|',1) for l in open(D+'/think.txt')]
CONTRAST=[l.rstrip('\n').split('|',3) for l in open(D+'/contrast.txt') if l[0]!='#' and l.count('|')>2]
COMBO=[l.rstrip('\n').split('|',2) for l in open(D+'/combos.txt') if l[0]!='#' and l.count('|')>1]
def held(g,ph): return int(hashlib.md5((g+'|'+ph).encode()).hexdigest(),16)%12==0
r=random.Random()
def num(s):
    a=r.randint(1,9); b=a+r.randint(1,9)
    for k,v in dict(N=r.choice([1,2,3,4,5,8,10,15,16,20,25,50]),K=r.choice([50,100,150,200,240,300,500,800]),S=r.choice([3,5,6,8,10,12,15,20,30,45,59,60,90]),M=r.choice([2,3,5,10]),A=a,B=b,C=b+r.randint(1,5),X=r.choice([200,300,413,600,800,1000,1080,1200,1920]),Y=r.choice([200,300,531,600,800,1000,1080,1350,1920])).items(): s=s.replace('{'+k+'}',str(v))
    return s
def fill(g,ph,pron=False,bare=False):
    """The phrase as pieces [text, tag], and the kind of thing it names."""
    segs=[]; kind=None; T=L[g]
    for part in re.split(r'(\{\w+\})',ph):
        m=re.match(r'^\{(\w+)\}$',part)
        if not m:
            if part: segs.append([part,'O'])
            continue
        s=m.group(1); vals=T[s]
        if s in NOUN:
            kind=NOUN[s]; pr=[v[1:] for v in vals if v[0]=='~']; full=[v for v in vals if v[0]!='~']
            segs.append([r.choice(pr) if pron and pr else noun(g,s,r.choice(full)),'O'])
        elif s=='w' and r.random()<.5: segs.append([r.choice(['%s','%s','"%s"'])%r.choice(SAYW[g]),'w'])
        else: segs.append([num(r.choice(vals)),SLOTTAG.get(s,s)])
    return segs,kind
MOD={'en':'wedding,cat,dog,holiday,school,product,old,new,birthday,concert,food,beach,car,family,profile,house,garden,football,baby,iphone,work,garden,selfie,sunset,class,group,party,travel'.split(',')}
OF={'en':'of my kid,of the garden,from the wedding,from last summer,of my car,from my trip,of the house,from my phone,from yesterday,of the kids,of my grandma,from the party'.split(','),'de':'von der hochzeit,vom urlaub,von den kindern,vom auto,von gestern,vom konzert'.split(','),'es':'de la boda,de las vacaciones,de los niños,del coche,de ayer,del concierto'.split(','),
 'fr':'du mariage,des vacances,des enfants,de la voiture,du concert'.split(','),'it':'del matrimonio,delle vacanze,dei bambini,della macchina,del concerto'.split(','),'pt':'do casamento,das férias,das crianças,do carro,do show'.split(',')}
DOCS='report,contract,bank statement,cv,resume,invoice,lease,essay,brochure,homework,manual,application,thesis,letter,price list,ticket,insurance papers'.split(',')
SAYW={'en':'happy birthday nana|for sale|good morning|my shop|merry christmas mum|not for reuse|the best team|sold out|love you|congratulations tim|welcome home|private|proof|john smith photography|get well soon|2026|save the date|thank you all'.split('|'),'de':'frohe weihnachten|zu verkaufen|danke oma|unser laden|willkommen|alles liebe tim'.split('|'),'es':'feliz navidad|se vende|gracias abuela|mi tienda|bienvenidos|te quiero'.split('|'),
 'fr':'joyeux noël|à vendre|merci mamie|ma boutique|bienvenue|je t\'aime'.split('|'),'it':'buon natale|vendesi|grazie nonna|il mio negozio|benvenuti|ti amo'.split('|'),'pt':'feliz natal|vende-se|obrigado vó|minha loja|bem-vindos|te amo'.split('|'),'hi':'शुभ दिवाली|बिक्री के लिए|धन्यवाद|मेरी दुकान|shaadi mubarak'.split('|'),'ja':'メリークリスマス|売り物|ありがとう|うちの店|新年おめでとう'.split('|'),'zh':'圣诞快乐|出售|谢谢奶奶|我的店|新年快乐|非卖品'.split('|')}
def noun(g,s,v):
    """More kinds of the same thing: "my wedding video", "the photo from last summer", "my bank statement"."""
    if g=='en' and s=='d' and r.random()<.25: return r.choice(['my ','this ','the '])+r.choice(DOCS)+r.choice(['',' pdf',''])
    if g=='en' and s in('p','v','a','pp') and r.random()<.2:
        w={'p':['photo','picture','pic','image'],'v':['video','clip'],'a':['recording','voice memo','voice note','audio'],'pp':['photos','pictures']}[s]; return r.choice(['my ','this ','the ','a '] if s!='pp' else ['my ','these ','the '])+r.choice(MOD['en'] if s!='a' else ['lecture','meeting','interview','band','podcast','choir'])+' '+r.choice(w)
    if g in OF and s in('p','v','pp') and r.random()<.12 and len(v.split())<3: return v+' '+r.choice(OF[g])
    return v
KEYS={'q':'w','w':'e','e':'r','r':'t','t':'y','y':'u','u':'i','i':'o','o':'p','a':'s','s':'d','d':'f','f':'g','g':'h','h':'j','j':'k','k':'l','n':'m','m':'n','c':'v','v':'b','b':'n','x':'c','z':'x'}
SLANG={'en':[('you','u'),('are','r'),('to ','2 '),('please','plz'),('picture','pic'),('photo','foto'),('video','vid'),('because','cuz'),('want to','wanna'),('going to','gonna'),('and','n'),("don't",'dont'),("can't",'cant'),("i'm",'im'),('something','smth'),('message','msg'),('this','dis')],
 'es':[('que','q'),('por','x'),('para','pa'),('foto','fotillo')],'fr':[("c'est",'c'),('que','k'),('je ','j '),("s'il te plaît",'stp')],'de':[('nicht','nich'),('das','des'),('ist','is'),('ein ','n ')],'pt':[('você','vc'),('que','q'),('para','pra'),('não','n')],'it':[('che','ke'),('per','x'),('non','nn')]}
import unicodedata
def strip_acc(s): return ''.join(c for c in unicodedata.normalize('NFD',s) if unicodedata.category(c)!='Mn')
def noise(g,segs,level):
    if r.random()<0.35*level and g in SLANG:
        for a,b in r.sample(SLANG[g],min(3,len(SLANG[g]))):
            for s in segs:
                if s[1]=='O' and r.random()<.7: s[0]=re.sub(r'\b'+re.escape(a),b,s[0]) if a[0].isalpha() else s[0].replace(a,b)
    if g in('es','fr','pt','de','it') and r.random()<.22*level:
        for s in segs: s[0]=strip_acc(s[0])
    if g not in('ja','zh','hi') and r.random()<.3*level:
        for _ in range(r.choice([1,1,2,3])):
            c=[s for s in segs if s[1] in('O','lang','plat') and len(s[0])>4]
            if not c: break
            s=r.choice(c); i=r.randrange(1,len(s[0])-1); ch=s[0][i]
            if not ch.isalpha(): continue
            k=r.randrange(4)
            if k==0: s[0]=s[0][:i]+s[0][i+1:]
            elif k==1 and s[0][i+1].isalpha(): s[0]=s[0][:i]+s[0][i+1]+ch+s[0][i+2:]
            elif k==2: s[0]=s[0][:i]+ch+s[0][i:]
            else: s[0]=s[0][:i]+KEYS.get(ch.lower(),ch)+s[0][i+1:]
    if r.random()<.15*level:
        for s in segs:
            if s[1]=='O': s[0]=re.sub(r"[,.!?']",'',s[0])
    if g in('ja','zh') and r.random()<.3:
        for s in segs:
            if s[1]=='O': s[0]=s[0].replace('、',r.choice([' ',''])).replace('，',r.choice([' ','']))
    return segs
FIRST_OK=lambda ph:len(ph)<70
OWN={h for v in HOME.values() for h in v}
class Gen:
    def __init__(s,split,seed):
        s.split=split; r.seed(seed)
        s.B={g:{i:[p for p in ps if held(g,p)==(split=='check')] for i,ps in BANK[g].items()} for g in LANGS}
        s.G={g:{i:[p for p in ps if held(g,p)==(split=='check')] for i,ps in GRAM[g].items()} for g in LANGS}
        for g in LANGS: s.B[g]={i:p for i,p in s.B[g].items() if p}
        s.said=[(q,i) for i,qs in APP['said'].items() for q in qs if held('said',q)==(split=='check')]
        s.flows=[(f['name'][g],f['steps'],g) for f in APP['flows'] for g in f['name'] if held('flow',f['name']['en'])==(split=='check')]
        s.work=[l.rstrip('\n').split('\t') for l in open(D+'/working.tsv') if not near(l.split('\t')[0])] if split=='train' else []
        s.prac=[l.rstrip('\n').split('\t') for l in open(D+'/practice.tsv') if l.count('\t')==3] if split=='train' else []
        s.tools=[(rt,t) for rt,t in APP['tools'].items() if rt in RX]
    def ctx(s,start,items,p=.5):
        if r.random()>p or start=='none': return None
        k=start; n='1'
        if start=='photos': k='photo'; n=r.choice(['2-5','more'])
        elif r.random()<.04: n='2-5'
        if k=='photo' and r.random()<.12: k='screenshot'
        m=[]; own=[x for i in items for x in MARKOF.get(i,'').split()]; base=KMARK.get('photo' if k=='screenshot' else k,['none']); q=r.random()
        if q<.5 and own: m=[r.choice(own)]
        elif q<.62: m=['unsure']
        elif q<.75: m=['unsure',r.choice(own or base),r.choice(base)]
        elif q<.85: m=[r.choice(MARKS)]                       # a wrong mark: the words have to win
        else: m=[r.choice(base)]
        if k=='pdf' and r.random()<.6: m.append(r.choice(['typed-pdf','scanned-pdf']))
        if n!='1' and r.random()<.5: m.append(r.choice(['same-kind','same-paper','mixed']))
        return k,n,list(dict.fromkeys(m))
    def one(s,g,i,pron=False):
        p=s.G[g].get(i)
        if p and r.random()<(.8 if i[0]=='>' else .5):
            for _ in range(5):
                x=opts(r.choice(p))
                if not near(x): return x
        return r.choice(s.B[g].get(i) or BANK[g].get(i) or BANK['en'][i])
    def wrap(s,g,segs):
        T=L[g]; sp='' if g in NOSPACE else ' '
        for _ in range(1 if r.random()<.85 else 2):
            if r.random()<.33: segs=[[r.choice(T['pre'])+sp,'O']]+segs
            if r.random()<.2: segs=segs+[[('' if g in NOSPACE else r.choice([' ',', ',' ']))+r.choice(T['post']),'O']]
        if r.random()<.25: segs=segs+[[r.choice(['?','.','!','...',' :)','??']),'O']]
        return segs
    def pack(s,g,segs,want,start,items,order,ctx,src,routes=None,plan=True):
        segs=noise(g,[list(x) for x in segs],1 if s.split=='train' else .7); t=''; sp=[]
        for a,b in segs:
            if b!='O': sp.append((len(t),len(t)+len(a),b))
            t+=a
        t=t.lower() if len(t.lower())==len(t) else ''.join(c.lower() if len(c.lower())==1 else c for c in t)
        if routes is None: routes=[x for i,v in items.items() if v>0 for x in homes(i)]
        return dict(t=t,sp=sp,want=want,start=start,it=items,ord=order,ctx=ctx,g=g,src=src,rt=[x for x in routes if x in RX],plan=plan)
    def lang(s): return 'en' if r.random()<.26 else r.choices(LANGS[1:],[1.1,1,1,2,1,2,1,1.1])[0]
    def steps(s,g,n):
        """n steps that follow on from one another."""
        B=s.B[g]; c=[i for i in B if i!='none' and i[0]!='>']; i=r.choice(c)
        if n==1: return [i]
        out=[i]; k=GIVES.get(i,'none') 
        while len(out)<n:
            nx=[j for j in c if j not in out and TAKES.get(j)==k and (k!='photo' or j in APP['blocks'] or j=='@media')]
            if k in('photo','pdf','audio') and r.random()<.3: nx=[j for j in c if j not in out and TAKES.get(j)=='text' and j in APP['blocks'] and j not in('textPdf','cleanText')]
            if k=='text' and len(out)==1 and r.random()<.2: nx+=['textPdf']
            nx=[j for j in nx if j in B and j not in out]
            if not nx: 
                if len(out)>1: break
                i=r.choice(c); out=[i]; k=GIVES.get(i,'none'); continue
            j=r.choice(nx); out.append(j); k=GIVES.get(j,'none')
        return out
    def do(s,want='do'):
        g=s.lang(); T=L[g]; q=r.random(); n=1 if q<.5 else 2 if q<.82 else 3 if q<.95 else 4
        st=s.steps(g,n); send=None
        if r.random()<.16: send=r.choice([x for x in ('>email','>message','>whatsapp') if x in s.B[g]] or [None])
        cannot=r.random()<.05 and 'none' in s.B[g]
        ph=[s.one(g,i) for i in st]
        order=list(range(len(st))); segs=[]; kind=None
        parts=[]
        for a,(i,p) in enumerate(zip(st,ph)):
            x,k=fill(g,p,pron=a>0 or r.random()<.2); parts.append(x); kind=kind or k
        seqd=r.random()<.12 and len(parts)==2
        if seqd: a,b=parts; segs=b+[[r.choice(T['rev']),'O']]+a                 # "B, but first A"
        else:
            j=r.choice(T['seq']) 
            for a,x in enumerate(parts):
                if a: segs.append([(r.choice(T['last']) if a==len(parts)-1 and a>1 and r.random()<.5 else j if r.random()<.5 else r.choice(T['seq'])),'O'])
                elif len(parts)>1: segs.append([r.choice(T['first']),'O'])
                segs+=x
        items={i:1 for i in st}; order=list(st)
        if send:
            x,_=fill(g,s.one(g,send)); segs+=[[r.choice(T['seq']),'O']]+x; items[send]=1; order.append(send)
        if cannot:
            x,_=fill(g,s.one(g,'none'),pron=True); segs+=[[r.choice(T['seq']),'O']]+x; items['none']=1
        if r.random()<.15:
            c=[i for i in T['neg'] if i not in items and (TAKES.get(i) in (TAKES.get(st[0]),GIVES.get(st[0])) or r.random()<.2)]
            if c:
                i=r.choice(c); w=r.choice(T['neg'][i]); items[i]=-1
                seg=[w,'O']; sep='，' if g=='zh' else '、' if g=='ja' else r.choice([', ',' but ' if g=='en' else ', ',' '])
                segs=segs+[[sep,'O'],seg] if r.random()<.8 else [seg,[sep,'O']]+segs
        start=kind or TAKES.get(st[0],'none'); c=s.ctx(start,st)
        if c is None and kind is None and TAKES.get(st[0]) in(None,'none'): start='none'
        if c is None and TAKES.get(st[0])=='text' and kind is None and r.random()<0: pass
        if TAKES.get(st[0])=='text' and kind in(None,'text') and r.random()<.3:       # the words come out of another kind of file
            k=r.choice(['photo','pdf','audio','link']); cc=s.ctx(k,st,1)
            if cc: c=cc; start=k
        if want=='build': 
            w=r.choice(T['build']); a,b=w.split('{x}'); segs=[[a,'O']]+segs+[[b,'O']]
        else: segs=s.wrap(g,segs)
        return s.pack(g,segs,want,start,items,order,c,'do%d'%len(st))
    def contrast(s):
        """One thing and not its neighbour: "the sound, not the picture"."""
        q=[x for x in CONTRAST if held(x[0],x[3])==(s.split=='check')] or CONTRAST; g0=r.choice(['en','en',r.choice(LANGS)]); q=[x for x in q if x[0]==g0] or q
        g,i,no,p=r.choice(q)
        for _ in range(5):
            x=opts(p)
            if not near(x): break
        x,k=fill(g,x); st=k or TAKES.get(i,'none'); return s.pack(g,s.wrap(g,x),'do',st,{i:1,no:-1},[i],s.ctx(st,[i]),'neg')
    def combo(s):
        g0=r.choice(['en','en','en',r.choice(LANGS)]); q=[x for x in COMBO if x[0]==g0 and held(x[0],x[2])==(s.split=='check')] or [x for x in COMBO if x[0]==g0]; g,st,p=r.choice(q); st=st.split('+')
        for _ in range(5):
            x=opts(p)
            if not near(x): break
        x,k=fill(g,x); k=k or TAKES.get(st[0],'none'); segs=x
        if r.random()<.3 and '>' not in st[-1]:
            e=r.choice(['>email','>message','>whatsapp']); y,_=fill(g,s.one(g,e)); segs=x+[[r.choice(L[g]['seq']),'O']]+y; st=st+[e]
        return s.pack(g,s.wrap(g,segs),'do',k,{i:1 for i in st},st,s.ctx(k,st),'do%d'%len(st))
    def negonly(s):
        """What must not happen said first or alone with one step: the step it forbids never counts as wanted."""
        g=s.lang(); T=L[g]; i=r.choice([x for x in T['neg']]); c=[j for j in s.B[g] if j!=i and j!='none' and j[0]!='>' and TAKES.get(j)==TAKES.get(i)]
        if not c: return s.do()
        j=r.choice(c); x,k=fill(g,s.one(g,j)); sep='，' if g=='zh' else '、' if g=='ja' else ', '
        a=[r.choice(T['neg'][i]),'O']; segs=[a,[sep,'O']]+x if r.random()<.4 else x+[[sep,'O'],a]
        st=k or TAKES.get(j,'none'); return s.pack(g,s.wrap(g,segs),'do',st,{j:1,i:-1},[j],s.ctx(st,[j]),'neg')
    def byfile(s):
        g=s.lang(); b=r.choice(BYFILE); ps=[p for p in b['s'][g] if held(g,p)==(s.split=='check')]
        if not ps: return s.do()
        p=r.choice(ps); key=r.choice(list(b['m'])); i=b['m'][key]; k,_,m=key.partition(':'); segs,_=fill(g,p)
        n=r.choice(['2-5','more']) if k=='photos' else '1'; kk='photo' if k=='photos' else k
        if kk=='photo' and not m and r.random()<.15: kk='screenshot'
        marks=[m] if m else [r.choice([x for x in KMARK.get(kk,['none']) if kk+':'+x not in b['m']] or ['none'])]
        if kk=='pdf': marks.append(r.choice(['typed-pdf','scanned-pdf']))
        if m and r.random()<.15: marks=['unsure',m,r.choice(KMARK.get(kk,['none']))]
        if k=='photos': marks.append(r.choice(['same-kind','same-paper','mixed']))
        x=s.pack(g,s.wrap(g,segs) if r.random()<.5 else segs,'open' if i=='@fileviewer' else 'do',k if k in START else 'none',{i:1} if i in IX else {},[i] if i in IX else [],(kk,n,marks),'file',routes=homes(i)); return x
    def tool(s):
        rt,t=r.choice(s.tools); g=s.lang(); q=r.random(); T=L[g]
        if q<.45: x=t['name'].get(g,t['name']['en'])
        elif q<.65 and t['keys']: x=' '.join(r.sample(t['keys'],min(len(t['keys']),r.choice([1,1,2])))); g='en'
        elif q<.8: x=t['blurb'].get(g,t['blurb']['en'])
        else: x=t['name'].get(g,t['name']['en']); w=r.choice(T['open']); a,b=w.split('{x}'); return s.pack(g,[[a+x+b,'O']],'open','none',{},[],None if r.random()<.8 else s.ctx(r.choice(START[:7]),[],1),'tool',routes=[rt],plan=False)
        it='@'+rt; return s.pack(g,[[x,'O']],'open','none',{it:1} if it in IX and rt not in OWN else {},[it] if it in IX and rt not in OWN else [],None,'tool',routes=[rt],plan=it in IX and rt not in OWN)
    def saying(s):
        q,i=r.choice(s.said); segs=[[q,'O']]; it='@'+i; plan=it in IX and i not in OWN
        return s.pack('en',s.wrap('en',segs),'do',TAKES.get(it,'none'),{it:1} if plan else {},[it] if plan else [],s.ctx(TAKES.get(it,'none'),[it],.3),'said',routes=[i],plan=plan)
    def flow(s):
        n,st,g=r.choice(s.flows); st=[x for x in st if x in IX]; start=TAKES.get(st[0],'none') if st else 'none'
        return s.pack(g,s.wrap(g,[[n,'O']]),'do',start,{i:1 for i in st},st,s.ctx(start,st,.3),'flow')
    def practice(s):
        i,k,no,q=r.choice(s.prac); st=[x for x in k.split('|')[0].split('+') if x in IX]; g=i.split('/')[-1] if '/' in i else 'en'
        if g not in LANGS: g='en'
        it={x:1 for x in st}
        if no in IX: it[no]=-1
        start=TAKES.get(st[0],'none') if st else 'none'
        return s.pack(g,[[q,'O']],'do',start,it,st,s.ctx(start,st,.25),'practice')
    def working(s):
        q,st=r.choice(s.work); st=[x for x in st.split('+') if x in IX]; g='en' if q.isascii() else 'xx'
        start=TAKES.get(st[0],'none') if st else 'none'
        return s.pack('en',[[q,'O']],'do',start,{i:1 for i in st},st,s.ctx(start,st,.25),'work')
    def other(s):
        g=s.lang(); T=L[g]; q=r.random(); sp=[]
        if q<.4: w=r.choice(T['find']); x=w.replace('{y}',r.choice(T['things'])); return s.pack(g,s.wrap(g,[[x,'O']]),'find','none',{},[],None,'find',routes=['memory'],plan=False)
        if q<.52:
            c=[x for x in THINK if held(x[0],x[1])==(s.split=='check')] or THINK; h,p=r.choice(c); return s.pack(h,s.wrap(h,[[opts(p),'O']]),'ask','none',{'@thinking':1},['@thinking'],None,'think',routes=['thinking'])
        if q<.7: 
            x=r.choice(T['ask']); return s.pack(g,s.wrap(g,[[x,'O']]),'ask','none',{},[],None if r.random()<.6 else s.ctx(r.choice(['photo','pdf','text']),['@receipts'],1),'ask',routes=['ask'],plan=False)
        x=r.choice(T['unclear']); return s.pack(g,[[x,'O']],'unclear','none',{},[],None if r.random()<.6 else s.ctx(r.choice(START[:7]),[],1),'unclear',routes=[],plan=True)
    def cannot(s):
        g=s.lang()
        if 'none' not in s.B[g]: return s.do()
        x,k=fill(g,s.one(g,'none')); return s.pack(g,s.wrap(g,x),'do',k or 'none',{'none':1},[],None if r.random()<.7 else s.ctx(r.choice(START[:7]),[],1),'none',routes=[])
    def next(s):
        q=r.random()
        if q<.05: return s.combo()
        if q<.56: return s.do()
        if q<.62: return s.do('build')
        if q<.64: return s.contrast()
        if q<.68: return s.negonly()
        if q<.77: return s.byfile()
        if q<.83: return s.tool()
        if q<.87: return s.saying()
        if q<.89: return s.flow() if s.flows else s.do()
        if q<.92: return (s.working() if r.random()<.4 else s.practice()) if s.work else s.do()
        if q<.965: return s.other()
        return s.cannot()
def head(c):
    """The file, as the reader sees it in front of the sentence."""
    return 'no file' if not c else ' '.join([c[0],c[1]]+[m if m in MARKS else 'none' for m in c[2]])
if __name__=='__main__':
    G=Gen(sys.argv[1] if len(sys.argv)>1 else 'train',int(sys.argv[2]) if len(sys.argv)>2 else 1); print(len(ITEMS),'items',len(ROUTES),'routes')
    for _ in range(int(sys.argv[3]) if len(sys.argv)>3 else 60):
        x=G.next(); print(x['src'],x['g'],'|',head(x['ctx']),'|',x['t'],'|',x['want'],x['start'],x['it'],[ (x['t'][a:b],c) for a,b,c in x['sp']],x['rt'])
