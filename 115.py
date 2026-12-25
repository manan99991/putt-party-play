if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def X(names,label,tool,t=14): print('\n=====',label); kill(); share(names); time.sleep(5); far(tool); time.sleep(t); shot(label)

def vid(f,tab,btn,tag,ext='mp4',lim=240,pre=None):
    try:
        sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out"'); kill(); share([f]); time.sleep(6); far('Trim or shrink'); time.sleep(9)
        r=ui(False)
        if tab and not tap(tab,s=6): print('##',tag,'NO TAB',r[:400]); return
        time.sleep(2)
        if pre: far(pre,5); time.sleep(1)
        t=time.time()
        if not far(btn,8): print('##',tag,'NO BUTTON',ui(False)[-500:]); shot(tag); return
        while time.time()-t<lim:
            time.sleep(3); r=ui(False)
            if 'Working' not in r and ' left' not in r and time.time()-t>5: break
        print('##',tag,f,int(time.time()-t),'s',r[-330:].replace('\n',' ')); shot(tag); last(ext,tag+'.'+ext,6)
    except Exception as e: print('##',tag,'ERR',repr(e)[:200])

globals().update(far=far,vid=vid)
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
n=10
def outs(m=3): print('FILES',sh(f'run-as {PKG} sh -c "find . -mmin -{m} -type f -size +0 | grep -v -E \\"arrived|databases|prefs|code_cache|profile|mlkit|history|datastore\\""')[-900:])
def grab(ext,name,m=3):
    f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find ./cache ./files -name \\"*.{ext}\\" -mmin -{m} | grep -v -E \\"arrived|history\\""').split('\n') if x.strip()]; print(ext,f[-4:]); f and pull(f[-1],name)
def B(tag,q,files,exts,secs=25,pw=None):
    print('\n#####',tag,'|',q); kill(); sh(f'pm clear {PKG}'); app(); time.sleep(3); tap('Skip',s=6); time.sleep(2)
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); r=ui(False)
    if 'See the steps instead' in r: tap('See the steps instead'); time.sleep(3); r=ui(False)
    if pw:
        e=d(className='android.widget.EditText')
        if e.exists: e.click(); time.sleep(.5); typ(pw); d.press('back') if False else None; time.sleep(1)
    print('PLAN',re.sub(r'\{(Change|Remove): [^}]*\} \| (Change|Remove) \| ','',r)[:420])
    if 'This will' not in r: shot(tag); return
    far('Build it'); time.sleep(5); b=ui(False).split(' | '); name=b[1]; print('NAME',name)
    if 'This will:' in b: shot(tag); print('NOT BUILT',ui(False)[:600]); return
    kill(); share(files); time.sleep(8); far(name); time.sleep(3); t=time.time()
    while time.time()-t<secs*10:
        r=ui(False)
        if ('Save or share' in r or 'Copy' in r) and 'Working' not in r and time.time()-t>8: break
        time.sleep(3)
    shot(tag); print('TOOK',int(time.time()-t)); print('RESULT',ui(False)[:1500]); outs(4)
    for x in exts: grab(x,f'{tag}.{x}',4)
def go_(*a):
    try: B(*a)
    except Exception as e: print('ERR',repr(e)[:300])


def R_(tool,btns,tag,ext='mp4'):
    try:
        sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out"'); kill(); share(['cut away.mov']); time.sleep(5); far(tool); time.sleep(12); shot(tag+'0'); print('##',tag,ui(False)[:700])
        for b in btns: far(b,8); time.sleep(2)
        t=time.time()
        while time.time()-t<240:
            time.sleep(4); r=ui(False)
            if 'Working' not in r and ' left' not in r and time.time()-t>8: break
        print('END',int(time.time()-t),r[-500:]); shot(tag); outs(6)
        f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find ./cache -mmin -5 -type f -size +2000c | grep -E \'\\.(mp4|mov|m4a)\' | grep -v arrived"').split('\n') if x.strip()]; print(f)
        for i,x in enumerate(f[-4:]): pull(x,f'{tag}-{i}.'+x.split('.')[-1])
    except Exception as e: print('ERR',repr(e)[:300])


def vid(f,tab,btn,tag,ext='mp4',lim=240,pre=None):
    try:
        sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out"'); kill(); share([f]); time.sleep(6); far('Trim or shrink'); time.sleep(9)
        r=ui(False)
        if tab and not tap(tab,s=6): print('##',tag,'NO TAB',r[:400]); return
        time.sleep(2)
        if pre: far(pre,5); time.sleep(1)
        t=time.time()
        if not far(btn,8): print('##',tag,'NO BUTTON',ui(False)[-500:]); shot(tag); return
        while time.time()-t<lim:
            time.sleep(3); r=ui(False)
            if 'Working' not in r and ' left' not in r and time.time()-t>5: break
        print('##',tag,f,int(time.time()-t),'s',r[-330:].replace('\n',' ')); shot(tag); last(ext,tag+'.'+ext,6)
    except Exception as e: print('##',tag,'ERR',repr(e)[:200])


n=10
for F,p in (('cut away.mov','c'),('heavy place.mov','h')):
    vid(F,'To MP4','Convert to MP4',p+'-mp4'); vid(F,'Mute','Remove the sound',p+'-mute'); vid(F,'Shrink','Shrink under',p+'-shrink'); vid(F,'Trim','Trim it',p+'-trim',pre='5 s')
def R2(tool,name,tag,lim):
    sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out"'); kill(); share(['cut away.mov']); time.sleep(5); far(tool); time.sleep(10); d.swipe(360,1200,360,500,.25); time.sleep(1); btn(name); t=time.time(); time.sleep(8)
    while time.time()-t<lim:
        r=ui(False)
        if ' left' not in r and '…' not in r and 'Stop' not in r: break
        time.sleep(5)
    shot(tag); print('##',tag,int(time.time()-t),ui(False)[-420:]); f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find . -mmin -12 -type f -size +2000c"').split('\n') if x.strip().endswith(('.mp4','.mov')) and 'arrived' not in x]; print(f)
    for i,x in enumerate(f[-3:]): pull(x,f'{tag}-{i}.mp4')

for F in ('face place.mov','heavy place.mov'):
    share_=F
    sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out cache/converted cache/Scrub*"'); kill(); share([F]); time.sleep(5); far('Hide faces and location'); time.sleep(10); d.swipe(360,1200,360,500,.25); time.sleep(1); btn('Scrub video'); t0=time.time(); time.sleep(8)
    while time.time()-t0<900:
        r=ui(False)
        if ' left' not in r and '…' not in r and 'Stop' not in r: break
        time.sleep(5)
    tag='hide-'+F[:4]; shot(tag); print('##',tag,int(time.time()-t0),ui(False)[-300:]); f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find ./cache -name Scrubbed* -mmin -20"').split('\n') if x.strip()]; f and pull(f[-1],tag+'.mp4')
    sh(f'run-as {PKG} sh -c "rm -rf cache/converted"'); kill(); share([F]); time.sleep(5); far("Change a file's format"); time.sleep(10); d.swipe(360,1200,360,500,.25); time.sleep(1); btn('Convert'); time.sleep(40); f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find ./cache/converted -type f"').split('\n') if x.strip()]; print('conv',f); f and pull(f[-1],'conv-'+F[:4]+'.mp4')
go_('turn','rotate my video to the right',['heavy place.mov'],['mp4'],30)
kill(); share(['cut away.mov']); time.sleep(5); far('Trim or shrink'); time.sleep(9); tap('Trim',s=6); time.sleep(2); print('TRIMPAGE',re.findall(r'Keep [^|]*',ui(False)))
print(crashed())
