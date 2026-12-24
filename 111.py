n=80
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1540]
        if f: b=f[-1]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
globals()['far']=far
def V(what,find_,tag,lim):
    app(); tap('What do you need'); typ('shrink '+what); time.sleep(2); tap('Shrink big '+what); time.sleep(5); far(find_); time.sleep(4)
    if has('Allow all'): print('ASKED'); tap('Allow all'); time.sleep(4)
    time.sleep(8); r=ui(False); print('LIST',r[:700]); m=re.search(r'\{?(Shrink \d+)',r) 
    for _ in range(6):
        if m: break
        d.swipe(360,1200,360,700,.25); time.sleep(.6); m=re.search(r'(Shrink \d+)',ui(False))
    print('PRESS',m and m[1]); far(m[1]); t=time.time()
    while time.time()-t<lim:
        r=ui(False)
        if 'send you notifications' in r: tap('Don’t allow',s=3)
        if 'left as' in r.lower() or "You'll get back" in r or 'Nothing was' in r or 'None of these' in r: break
        time.sleep(4)
    shot(tag); print('RESULT',int(time.time()-t),r[:2200]); return r
globals()['V']=V

def st(): print(sh('content query --uri content://media/external/video/media --projection _display_name:_size:datetaken | grep heavy')); print(sh('ls -la /sdcard/DCIM/Camera | grep -iE "heavy|trash"'))
r=V('videos','Find big videos','sv',500); m=re.search(r'(Keep \d+ smaller cop\w+|Keep the smaller copy)',r); print(m and m[1])
if m:
    far(m[1]); time.sleep(6); print('SYSTEM',ui(False)[:300]); tap('Allow',s=4); time.sleep(8); print(ui(False)[:400])
st()
for f in sh('ls /sdcard/DCIM/Camera').split('\n'):
    if 'heavy' in f and '(1)' in f: adb('pull','/sdcard/DCIM/Camera/'+f.strip(),f'{OUT}/{now}/s-heavy.mp4')
