n=10
if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first'); print('FIRST',ui(False)[:600])
if has('Skip'): tap('Skip',s=4)
n=10
sh('settings put system font_scale 1.0'); app(); d.click(360,250) if False else None
for nm in ('Photo','Video','PDF','Audio','File'):
    app(); tap(nm,s=8); time.sleep(3); shot('home-'+nm); print('\n##',nm,ui(False)[:900]); back(); time.sleep(1); print('BACK',ui(False)[:120])
app(); tap('Save spot',s=6); time.sleep(4); shot('spot'); print('\n## SPOT',ui(False)[:700]); print(deny()); time.sleep(3); shot('spot2'); print(ui(False)[:500])
for nm in ('Find your subscriptions','Free up space','My stuff','Settings'):
    app(); tap(nm,s=8) or tap('Try it',s=4); time.sleep(4); shot(nm[:9]); print('\n##',nm,ui(False)[:1100])
app(); tap('All helpers',s=8); time.sleep(3); shot('all'); print('\n## ALL',ui(False)[:900]); print(crashed())
n=40
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def look(t,x=900): time.sleep(2); shot(t); print('\n##',t,ui(False)[:x])
# picks a photo from Home, as a person does
app(); tap('Photo',s=8); time.sleep(3); f=[x for x in find('Photo taken')]; b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1); tap('Add',s=3) or tap('Done',s=3); time.sleep(6); look('picked',1500)
app(); tap('Save spot',s=6); tap('Allow location',s=5); time.sleep(3); look('locask',500); tap('While using the app',s=5); time.sleep(4); look('spot2'); tap('Drop',s=4) or tap('Save',s=4); time.sleep(3); look('spot3')
go('qr code','Make a QR code'); 
go('timer','Timer'); go('split a bill','Split a bill'); go('unit','Convert'); go('invoice','Invoices'); 
go('notes','Notes from a meeting')
app(); tap('What do you need'); typ('make my photo smaller',True); time.sleep(2); look('typed',700); tap('Build it for me'); time.sleep(7); look('plan'); far('Build it'); time.sleep(4); look('built')
app(); tap('What do you need'); typ('fly me to the moon',True); time.sleep(2); tap('Build it for me'); time.sleep(7); look('nothing')
print(crashed())
# more of an ordinary quarter of an hour
def look2(t,x=700): time.sleep(2); shot(t); print('\n##',t,ui(False)[:x])
app(); tap('My stuff'); time.sleep(2); e=d(className='android.widget.EditText'); 
app(); tap('What do you need'); typ('remind me to call mum tomorrow at 6pm',True); time.sleep(3); tap('Set this reminder',s=6); time.sleep(4); look2('rem'); tap('Allow',s=4); time.sleep(3); look2('rem2'); app(); tap('My stuff'); time.sleep(3); look2('mine',1500)
for q,nm in (('compare prices','Compare prices'),('level','Level and compass'),('magnify','See, read or magnify'),('scan','Scan a document'),('storage','Free up space'),('flash','Flashlight'),('password','Lock a PDF'),('speed','Speedometer')): go(q,nm)
app(); tap('Settings'); time.sleep(2); tap('Theme'); time.sleep(3); look2('theme'); app(); tap('Settings'); time.sleep(2); tap('Help and how-tos'); time.sleep(3); look2('help')
d.set_orientation('l'); time.sleep(2); app(); shot('land'); print('LAND',ui(False)[:300]); d.set_orientation('n'); print(crashed()); print('ANR',sh('ls /data/anr 2>/dev/null | head; logcat -d | grep -c "ANR in com.tenzy"'))
