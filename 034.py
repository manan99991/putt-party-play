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
app(); shot('home'); print(ui(False)[:900]); app(); tap('What do you need'); typ('autorun'); time.sleep(3); shot('auto'); print('AUTORUN', ui(False)[:400])
kill(); share(['VID_beach.mp4']); time.sleep(6); print('PRO MARKS',ui(False).count('PRO'))
sh('settings put system font_scale 2.0'); time.sleep(2); app(); shot('home2'); kill(); share(['IMG_2041.jpg','IMG_2044.jpg']); time.sleep(25); shot('big'); sh('settings put system font_scale 1.3'); time.sleep(2); app(); shot('home13'); sh('settings put system font_scale 1.0')
kill(); share(['Screenshot_20261201-094100.png']); time.sleep(14); r=ui(False); 
app(); tap('What do you need'); typ('make my photo black and white',True); time.sleep(2); tap('Build it for me'); time.sleep(7); shot('fplan'); print('FREE PLAN',ui(False)[:900])
sh('svc wifi disable; svc data disable'); time.sleep(3); go('translate','Translate anything'); tap('Translate',i=1); time.sleep(8); shot('troff'); print(ui(False)[-420:]); sh('svc wifi enable; svc data enable'); print(crashed())
