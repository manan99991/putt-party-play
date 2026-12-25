"""The rules and the reader together: one answer, or one short question with two choices. Frozen on sets 1 to 9 and the apart sentences.
python both.py folder rules.tsv [answers.tsv] : with a file of your own only counts are printed. The same decision is in phone/Settle.kt and Settle.swift."""
import dont,sys as _s;_s.path.insert(0,__import__('os').path.dirname(__import__('os').path.abspath(__file__)));from safety import guard
import sys,re,itertools,numpy as np,gen,tok,score,onnxruntime as ort
sig=score.sig
def sure(o,steps):
    """How likely the whole plan is: every step in it and every step left out."""
    on=np.where(o[3]>0,-9.,o[2]); s={gen.IX[x] for x in steps}
    return float(np.exp(sum(np.log(sig(v if i in s else -v)+1e-9) for i,v in enumerate(on))))
def fits(steps):
    """Each step can work with what the one before it hands on (photos, pages, links and films are read or listened to first)."""
    k=None
    for x in steps:
        if x[0]=='>' or x=='none': continue
        t=gen.TAKES.get(x)
        if k and t and t not in(k,'none') and not(t in('text','link','photo') and k in('text','photo','pdf')) and not(t=='text' and k in('audio','video')) and not(t=='audio' and k=='video'): return False
        g=gen.GIVES.get(x,'none'); k=g if g!='none' else k
    return True
# Words that speak against a step that would do the reverse. Such a plan is never started, only offered.
KEEP=r"\b(keep|leave|stay|don'?t|without removing|behalt\w*|lass\w*|bleib\w*|deja|dejar|conserva|garde|gardez|laisse|lascia|tieni|mantieni|deixa|mant[eé]m|fica com|rakho|rehne)\b|रहने|रखो|残|そのまま|保留|留着|不要去|别去"
OFF=r"\b(remove|take\w*|get rid|off|without|stop asking|not ask|unlock\w*|open\w*|no longer|any ?more|entfern\w*|l[oö]sch\w*|weg|ohne|entsperr\w*|aufheb\w*|kein\w*|sin|quita\w*|elimina\w*|desbloque\w*|enl[eè]ve\w*|retire\w*|supprime\w*|sans|d[eé]verrouill\w*|togli\w*|rimuovi\w*|senza|sblocca\w*|tira\w*|remova|sem|desbloqueia|hata\w*|nikal\w*|unlock)\b|हटा|निकाल|खोल|बिना|外|解除|なし|なく|消|去掉|取消|解锁|删|不要"
PASS=r"password|passwor|passcode|\bcode\b|passwort|contrase|clave|mot de passe|\bsenha\b|पासवर्ड|パスワード|鍵|ロック|密码|暗証"
SOUND=r"\b(sound|audio|music|song|voice|ton|musik|sonido|audio|m[uú]sica|son|musique|suono|musica|som|awaa?z)\b|आवाज|音|声|声音"
FACE=r"\b(faces?|people|gesichter|caras|visages|facce|volti|rostos|chehre)\b|चेहर|顔|脸"
PLACE=r"\b(location|place|gps|ort|standort|ubicaci[oó]n|lieu|position|posizione|luogo|localiza[cç][aã]o)\b|लोकेशन|位置|場所|地点"
GONE=r"\b(remove|removing|get rid|delete|mute|silence|kill|entfern\w*|l[oö]sch\w*|quita\w*|elimina\w*|borra\w*|enl[eè]ve\w*|supprime\w*|coupe|togli\w*|rimuovi\w*|elimina|tira|remova|apaga|hata\w*|band karo)\b|हटा|बंद|消|なく|去掉|删|关掉"
SIZE=r"\b(size|smaller|shrink\w*|compress\w*|quality|megabytes?|mb|kleiner|verkleiner\w*|größe|tamaño|reduc\w*|taille|r[eé]dui\w*|dimensione|ridu\w*|tamanho|diminu\w*)\b|साइज़|छोटा|小さく|サイズ|压缩|变小|大小"
ONEPIC=r"\b(separate|own page|each page|one per page|a page each|not (?:one|a single) (?:picture|image)|einzeln|jede seite|por separado|cada p[aá]gina|s[eé]par[eé]|chaque page|separat\w*|ogni pagina)\b|अलग|別々|一枚ずつ|分开|每页"
def against(text,steps):
    if dont.against(text,steps) or guard.ask(text,list(steps)): return True
    t=text.lower(); near=lambda a,b:re.search('(?:'+a+r').{0,24}(?:'+b+')|(?:'+b+r').{0,24}(?:'+a+')',t)
    return bool(('pdfLock' in steps and re.search(PASS,t) and near(OFF,PASS)) or ('videoMute' in steps and near(KEEP,SOUND)) or ('videoAudio' in steps and near(GONE,SOUND)) or ('hideSensitive' in steps and near(KEEP,FACE)) or ('stripLocation' in steps and (near(KEEP,PLACE) or near(r"\\b(don'?t|do not|never|nicht|no|ne|non|não|mat)\\b|しないで|不要|别",PLACE))) or ('shrinkImage' in steps and (near(KEEP,SIZE) or near(r"\\b(don'?t|do not|without|not|nicht|ohne|no|sin|sans|ne|senza|não|sem|mat)\\b|しないで|不要|别",SIZE))) or ('@collage' in steps and re.search(ONEPIC,t)))
class Both:
    def __init__(s,D):
        s.T=tok.Tok(D+'/pieces.tsv'); o=ort.SessionOptions(); o.intra_op_num_threads=2; s.S=ort.InferenceSession(D+'/reader-int8.onnx',o,providers=['CPUExecutionProvider']); s.mem={}
    def read(s,t):
        if t not in s.mem:
            i=[0]+s.T.enc('no file',24)[0]+[2]+s.T.enc(t,72)[0]+[2]; s.mem[t]=[x[0] for x in s.S.run(None,{'ids':np.array([i]),'mask':np.ones((1,len(i)),dtype=np.int64)})]
        return s.mem[t]
    def answer(s,t,r,L):
        """r: what the rules say: [plans best first, '?' first when they'd ask themselves], sure or not. ('plan',[steps]) or ('ask',[a,b])."""
        o=s.read(t); mine=score.plans(*o[2:5]); no={gen.ITEMS[k] for k in np.where(o[3]>0)[0]}; ru,rs=r; ru=[x for x in ru if x!=['?']]; rasks=len(ru)<len(r[0])
        n=lambda x:frozenset(score.norm(x)); a=mine[0]; p=sure(o,a); b=ru[0] if ru else None
        ok=fits(a) and not against(t,a)
        if b and n(a)==n(b): return ('plan' if ok or fits(a) and p>.97 else 'ask'),[a]+([mine[1]] if not ok and len(mine)>1 else []),'agree'
        need=L[0]
        if b and rs and not rasks and b!=['none'] and not(set(b)&no): need=L[1]                 # the rules are sure of something else
        if ok and p>=need: return 'plan',[a],'reader'
        second=b if b and b!=['none'] and (rs or p<L[2]) and not(set(b)&no) else next((m for m in mine[1:] if fits(m)),b or a)
        return 'ask',[a,second],'ask'
def rules(path): return {l.split('\t')[0]:([x.split('+') for x in l.rstrip('\n').split('\t')[1].split('|')],l.rstrip('\n').split('\t')[2]=='1') for l in open(path)}
def run(B,R,rows,L):
    t={}; miss=[]
    for i,k,no,s in rows:
        kind,ps,by=B.answer(s,R.get(i,([['none']],False)),L); g=score.lang(s,i)
        ok=score.right(ps[0],k); h=any(score.right(p,k) for p in ps); op=kind=='plan' and score.opposite(ps[0],k,no)
        for z in('all',g):
            c=t.setdefault(z,dict(n=0,right=0,asked=0,both=0,wrong=0,opp=0)); c['n']+=1
            if kind=='plan': c['right']+=ok; c['wrong']+=not ok; c['opp']+=op
            else: c['asked']+=1; c['both']+=h
        if op or not h: miss.append((i,s,by,' / '.join('+'.join(p) for p in ps),k.split('|')[0],'OPPOSITE' if op else ''))
    return t,miss
def show(name,t):
    print('\n==',name); print('%-5s %4s %6s %7s %18s %6s %9s'%('','of','right','asked','right one offered','wrong','opposite'))
    for g,c in t.items(): print('%-5s %4d %6d %7d %18d %6d %9d'%(g,c['n'],c['right'],c['asked'],c['both'],c['wrong'],c['opp']))
LIMITS=(.7,.9,.3)
if __name__=='__main__':
    B=Both(sys.argv[1]); R=rules(sys.argv[2]); load=lambda f:[l.rstrip('\n').split('\t') for l in open(f) if l.count('\t')==3]
    if len(sys.argv)>3: show('rules and reader together',run(B,R,load(sys.argv[3]),LIMITS)[0]); sys.exit()
    for f in('sets1-9','apart'):
        rows=load(gen.D+f'/{f}.tsv'); t,m=run(B,R,rows,LIMITS); show(f,t)
        for x in m: 
            if f=='sets1-9' or x[5]: print(' | '.join(x))
        for L in itertools.product((.3,.4,.5,.6,.7,.8),(.8,.9,.97),(.3,)):
            c=run(B,R,rows,L)[0]['all']; print(L,c)
