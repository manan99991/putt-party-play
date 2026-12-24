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


n=300
def day(k,txt):
    open('/tmp/d.txt','w').write(txt); adb('push','/tmp/d.txt',f'/sdcard/Download/d{k}.txt'); sh('content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(3)
    kill(); share([f'd{k}.txt']); time.sleep(6); far('Make a calendar event'); time.sleep(3); far('Run',4); time.sleep(8); r=ui(False); print('##',k,txt[:60].replace('\n',' / '),'=>',r[-420:]); shot(f'd{k}'); x=[y for y in sh(f'run-as {PKG} sh -c "find ./cache -name \'*.ics\' -mmin -1"').split('\n') if y.strip()]; x and pull(x[-1].strip(),f'd{k}.ics')
kill(); sh(f'pm clear {PKG}'); app(); time.sleep(3); tap('Skip',s=6); app(); tap('What do you need'); typ('turn this text into a calendar event',True); time.sleep(2); tap('Build it for me'); time.sleep(8); far('Build it'); time.sleep(4); print(ui(False)[:200])
for k,t in enumerate(['return the drill, 14 days from Nov 28','Team lunch three days after 10 January at noon','Pay the plumber two weeks before 1 March 2027','Dentist a week from Friday 9:30','Parents evening on the day after tomorrow at 6pm']):
    try: day(k,t)
    except Exception as e: print('ERR',k,repr(e)[:200])
put('notes.txt'); 
kill(); share(['notes.txt']); time.sleep(6); far('Make a calendar event'); time.sleep(3); far('Run',4); time.sleep(8); shot('list'); print('## LIST',ui(False)[-700:])
for t in ('remind me to return the drill 14 days from Nov 28','remind me to call the bank three days after the 10th','remind me to water the plants in a couple of days at 8'):
    app(); tap('What do you need'); typ(t,True); time.sleep(3); r=ui(False); tap('Set this reminder',s=5) or tap('Build it for me',s=4); time.sleep(6); shot('rem'); print('\n## REM',t,'=>',ui(False)[:900])
for t in ('add captions to my video but only the first minute','keep the first minute and a half of my video','keep a couple of minutes of my video','keep only the first 1:30 of my video','join my two videos and mute them'):
    app(); tap('What do you need'); typ(t,True); time.sleep(2); tap('Build it for me',s=6); time.sleep(8); r=ui(False); i=max(r.find('This will'),0); print('\n## PLAN',t,'=>',re.sub(r'\{[^}]*\} \| ','',r[i:])[:420])
print(crashed())
