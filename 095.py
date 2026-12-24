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


n=330
def spd(chip,tag,lim=300):
    kill(); share(['VID_beach.mp4']); time.sleep(6); far('Trim or shrink'); time.sleep(12); tap('Speed',s=6); time.sleep(2)
    if tag=='f10': shot('vsp'); print('PAGE',ui(False)[:1200])
    far(chip,6); time.sleep(1); r=ui(False); print('CHOSEN',re.findall(r'[^|]*→[^|]*',r)); far('Change speed',6) or far('Make',4); t=time.time()
    while time.time()-t<lim:
        r=ui(False)
        if time.time()-t>8 and 'Working' not in r and 'left' not in r: break
        time.sleep(4)
    shot(tag); print(tag,int(time.time()-t),ui(False)[-500:]); last('mp4',tag+'.mp4',4)
for a in (('10x faster','f10'),('3x slower','s3')):
    try: spd(*a)
    except Exception as e: print('ERR',repr(e)[:200])
go_('join','join two videos into one',['VID_beach.mp4','VID_upright.mov'],['mp4'],40)
go_('ev','turn this text into a calendar event',['notes.txt'],['ics'],10)
print(crashed())
