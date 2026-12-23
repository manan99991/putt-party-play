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
kill(); share(['Lease agreement.pdf']); time.sleep(5); far('Lock a PDF'); time.sleep(6); shot('lock'); ui()
app(); shot('home'); app(); tap('What do you need'); typ('autorun'); time.sleep(3); shot('auto'); print('AUTORUN', ui(False)[:500])
sh('settings put system font_scale 2.0'); time.sleep(2); kill(); share(['IMG_2041.jpg','IMG_2044.jpg']); time.sleep(25); shot('big'); ui(); sh('settings put system font_scale 1.0')
kill(); share(['Screenshot_20261201-094100.png']); time.sleep(14); shot('tbl'); print('TABLE PLACE',[w for w in ui(False).split(' | ')][:40])
sh('svc wifi disable; svc data disable'); time.sleep(3); go('translate','Translate anything'); tap('Translate',i=1); t=time.time(); l=''
while time.time()-t<40:
    r=ui(False); k=r[r.find('| To |'):][:260]
    if k!=l: print(int(time.time()-t),k); l=k
    time.sleep(3)
shot('troff'); sh('svc wifi enable; svc data enable'); print(crashed())
