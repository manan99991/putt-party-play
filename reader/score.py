"""What the reader says, set against the answer key. The same rules of counting for the reader and for today's rules."""
import sys,math,itertools,numpy as np,gen
FETCH={'readText','pdfText','speechText','videoAudio','pageText','cleanText','@fileviewer'}
SAME={'@converter':'convertImage','@scrubber':'hideSensitive','@translate':'translate','@sticker':'sticker','@meme':'meme','@faceemoji':'emojiFaces','@safety':'scamCheck','@pricecheck':'priceCompare','@identify':'identify','@post':'postTo','@soundboard':'voiceChange','@lens':'readAloud','@voice':'speechText','@cards':'businessCard','@speechnotes':'@meetingnotes','@shrinkphotos':'@reclaim','@shrinkvideos':'@reclaim','@audiolab':'@audiolab'}
def norm(steps):
    t=[SAME.get(x,x) for x in steps if x and x!='combine']; core=[x for x in t if x not in FETCH]; return core or t[-1:]
def right(steps,key,order=False):
    a=norm(steps); f=tuple if order else frozenset
    return any(f(a)==f(norm(k.split('+'))) for k in key.split('|'))
FIGHT=[{'videoMute','videoAudio'},{'pdfLock','@pdfprotect'}]
def opposite(steps,key,no,want_all=None):
    """Does the reverse: a step that was forbidden, or taking out what was to be kept."""
    s=set(norm(steps))|set(steps)
    if no and no in s: return True
    k=set().union(*[set(x.split('+')) for x in key.split('|')])
    return bool(('videoMute' in s and 'videoMute' not in k and 'videoAudio' in k) or ('videoAudio' in s and 'videoAudio' not in k and 'videoMute' in k) or ('pdfLock' in s and 'pdfLock' not in k and '@pdfprotect' in k))
def sig(x): return 1/(1+np.exp(-x))
# Two names for one job: only the surer one stays.
TWINS=[('rewrite','@textstudio'),('actionItems','@planner'),('actionItems','@meetingnotes'),('makeTable','@scancsv'),('pdfLock','@pdfprotect'),('videoGif','@gifmaker'),('priceCompare','@pricelist'),('@animate','@beatreel'),('photoPdf','@pdfconvert'),
 ('summarize','@terms'),('videoTrim','@video'),('pdfPages','@pdfpages'),('stamp','@pdfsign'),('expenseRow','makeTable'),('pullReceipt','@receipts'),('expenseRow','@receipts'),('readAloud','speechText'),('@trailer','@animate'),('@docs','photoPdf'),('textPdf','photoPdf'),('wifiQr','makeQr'),('contactQr','makeQr'),('videoAudio','@audioconvert')]
EITHER=[('videoMute','videoAudio')]                          # one is the other's reverse: both only when both are very sure
# One saying, several steps: which one depends on what the step before it hands on.
FAMILY=[dict(photo='photoPdf',text='textPdf'),dict(photo='shrinkImage',video='videoShrink',pdf='pdfShrink',audio='@audiocompress'),dict(photo='readText',pdf='pdfText',audio='speechText',link='pageText')]
def repair(steps):
    out=[]; k=None
    for a,x in enumerate(steps):
        for f in FAMILY:
            if a and k in f and x in f.values() and f[k]!=x and f[k] not in steps: x=f[k]; break
        if x not in out: out.append(x)
        g=gen.GIVES.get(x,'none'); k=g if g!='none' else k
    # sound that is worked on afterwards wasn't to be thrown away
    if 'videoMute' in out and 'videoAudio' not in out and any(gen.TAKES.get(x)=='audio' for x in out[out.index('videoMute')+1:]): out[out.index('videoMute')]='videoAudio'
    return out
def spans(text,where,tags):
    """Places in the sentence from the pieces' marks: whole words, and one piece left out in the middle doesn't break a value in two."""
    v=[]; last=-9
    for i,((s,e),k) in enumerate(zip(where,tags)):
        if not k: continue
        if v and v[-1][0]==k and i-last<=2: v[-1][2]=e
        else: v.append([k,s,e])
        last=i
    w=lambda c:c.isalnum() and ord(c)<0x2e80 or 0x900<=ord(c)<0x980
    for x in v:
        while x[1]>0 and w(text[x[1]-1]) and w(text[x[1]]): x[1]-=1
        while x[2]<len(text) and w(text[x[2]]) and w(text[x[2]-1]): x[2]+=1
    return [(gen.TAGS[k],s,e) for k,s,e in v]
def plans(on,off,order,n=3,routes=None):
    """The likeliest plans, best first: steps over the line, then the same with the least sure ones turned round."""
    on=np.where(off>0,-9.,on).astype(float)
    for x,y,top in [(*t,3) for t in TWINS]+[(*t,6) for t in EITHER]:
        i,j=gen.IX[x],gen.IX[y]
        if on[i]>0 and on[j]>0:
            k=i if on[i]<on[j] else j
            if on[k]<top: on[k]=-min(on[k],1.)
    p=sig(on); c=np.argsort(-np.abs(on)*-1)[:6]; base=on>0; out=[]
    for r in range(0,3):
        for fl in itertools.combinations(c,r):
            b=base.copy(); b[list(fl)]^=True
            if not b.any(): continue
            out.append((float(np.abs(on[list(fl)]).sum()) if fl else 0.,[gen.ITEMS[i] for i in sorted(np.where(b)[0],key=lambda i:order[i])]))
    if not base.any():
        for i in np.argsort(-on)[:3]: out.append((float(-on[i]),[gen.ITEMS[i]]))
    out.sort(key=lambda x:x[0]); seen=[];res=[]
    for _,s in out:
        s=repair(s); k=frozenset(norm(s))
        if k not in seen: seen.append(k); res.append(s)
        if len(res)==n: break
    return res
_hint=dict(es='foto esta este pdf con por quita convierte haz saca borra resume une corta gira traduce hazme pasa nimm lee'.split())
def lang(s,i=''):
    import re
    if '/' in i: return i.split('/')[-1]            # said with the id: 10-1/de
    if ':' in i: return i.split(':')[0]
    if re.search('[\u0900-\u097f]',s): return 'hi'
    if re.search('[\u3040-\u30ff]',s): return 'ja'
    if re.search('[\u4e00-\u9fff]',s): return 'zh'
    w=s.lower().split(); f=w[0]
    if f in 'schneide mach entferne übersetze fasse lies setze sperre kürze drehe nimm'.split(): return 'de'
    if f in 'transforme supprime mets enlève découpe cache traduis réduis fais'.split() and not s.startswith('transforme esta'): return 'fr'
    if f in 'rimuovi riduci trascrivi taglia unisci crea leggi'.split(): return 'it'
    if f in 'junte transforme diminua tira corta converte'.split() and not s.lower().startswith('corta los'): return 'pt'
    if f in 'corta haz convierte saca borra quita resume une gira lee hazme traduce pasa quítale'.split(): return 'es'
    return 'en'
def report(name,rows):
    """rows: id, sentence, key, forbidden, [plans best first]"""
    tot={}; bad=[]
    for i,s,key,no,pl in rows:
        g=lang(s,i)
        a=bool(pl) and right(pl[0],key); b=not a and any(right(p,key) for p in pl[1:3]); o=bool(pl) and opposite(pl[0],key,no); od=a and right(pl[0],key,True)
        for k in('all',g): t=tot.setdefault(k,[0]*6); t[0]+=1; t[1]+=a; t[2]+=b; t[3]+=not(a or b); t[4]+=o; t[5]+=od
        if not a: bad.append((i,s,'+'.join(pl[0]) if pl else '-',key,'tap' if b else 'WRONG','OPPOSITE' if o else ''))
    print('\n==',name); print('%-5s %5s %6s %5s %6s %9s %11s'%('','of','right','tap','wrong','opposite','right+order'))
    for k,t in tot.items(): print('%-5s %5d %6d %5d %6d %9d %11d   %.0f%%'%(k,*t,100*t[1]/t[0]))
    return bad
