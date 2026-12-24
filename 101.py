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
def getall(tag):
    for f in [x for x in sh('ls -a /sdcard/DCIM/Camera').split('\n')]:
        f=f.strip()
        if re.search('place|plain',f) and f.endswith('.jpg') and 'trashed' not in f: adb('pull',f'/sdcard/DCIM/Camera/{f}',f'{OUT}/{now}/{tag}-{f}'); print('got',f)

globals()['getall']=getall
def st(): print(sh(f'dumpsys package {PKG} | grep -E "(MEDIA_LOCATION).*granted"')); print(sh('ls -la /sdcard/DCIM/Camera | grep -iE "place|plain|trash"'))
def keep(tag):
    r=V('photos','Find big photos',tag,400); m=re.search(r'(Keep \d+ smaller cop\w+|Keep the smaller copy)',r); print(m and m[1])
    if m: far(m[1]); time.sleep(6); print('SYSTEM',ui(False)[:250]); tap('Allow',s=4); time.sleep(6)
    st(); getall(tag)
keep('on')
sh('rm "/sdcard/DCIM/Camera/place (1).jpg" "/sdcard/DCIM/Camera/plain (1).jpg"'); put('place.jpg','plain.jpg',to='DCIM/Camera')
sh(f'pm revoke {PKG} android.permission.ACCESS_MEDIA_LOCATION; pm set-permission-flags {PKG} android.permission.ACCESS_MEDIA_LOCATION user-set user-fixed'); time.sleep(2); keep('off')
r=V('videos','Find big videos','von',400); st(); print(crashed())
