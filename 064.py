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
go_('table1','turn a photo of a table into a spreadsheet',['materials.jpg'],['csv','xlsx'])
go_('table2','turn a photo of a table into a spreadsheet',['Screenshot_20261201-094100.png'],['csv','xlsx'])
go_('card','turn a business card into a contact',['dentist card.jpg'],['vcf'])
go_('event','turn a poster into a calendar event',['poster.jpg'],['ics'])
go_('lock','lock my pdf with a password',['Lease agreement.pdf'],['pdf'],25,'maple77')
go_('scan','read the text out of a scanned pdf',['council letter.pdf'],['txt'],40)
go_('pages','put all my photos into one pdf and lock it with a password',['council 1.jpg','council 2.jpg','council 3.jpg'],['pdf'],30,'maple77')
go_('ocr','make my scanned pdf searchable',['council letter.pdf'],['pdf'],40)
print(crashed())
