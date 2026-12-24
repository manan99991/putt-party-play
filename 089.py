n=170
sh('rm "/sdcard/DCIM/Camera/place (1).jpg" "/sdcard/DCIM/Camera/plain (1).jpg"'); put('place.jpg','plain.jpg',to='DCIM/Camera'); u=uri('place.jpg')[0]
print('WHOLE',sh('md5sum /sdcard/DCIM/Camera/place.jpg')); print('AS TENZY',sh(f'run-as {PKG} md5sum /sdcard/DCIM/Camera/place.jpg'))
print('OPS',sh(f'cmd appops get {PKG} | grep -iE "media|storage"'))
# only some photos chosen, as a careful person does
for p in ('READ_MEDIA_IMAGES','READ_MEDIA_VIDEO','ACCESS_MEDIA_LOCATION','READ_MEDIA_VISUAL_USER_SELECTED'): sh(f'pm clear-permission-flags {PKG} android.permission.{p} user-set user-fixed; pm revoke {PKG} android.permission.{p}')
app(); tap('What do you need'); typ('shrink photos'); time.sleep(2); tap('Shrink big photos'); time.sleep(5); far('Find big photos'); time.sleep(4); print('ASK',ui(False)[:300]); shot('sel0'); tap('Select photos',s=6); time.sleep(5); shot('sel1'); print('PICK',ui(False)[:900])
f=find('Photo taken')
for x in f[:4]: b=x['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(.7)
shot('sel2'); tap('Allow',s=4) or tap('Add',s=4) or tap('Done',s=4); time.sleep(8); shot('sel3'); r=ui(False); print('LIST',r[:900]); print(sh(f'dumpsys package {PKG} | grep -E "(MEDIA_).*granted"'))
print('AS TENZY',sh(f'run-as {PKG} md5sum /sdcard/DCIM/Camera/place.jpg'))
m=re.search(r'(Shrink \d+)',r)
if m:
    far(m[1]); time.sleep(20); shot('sel4'); print('RESULT',ui(False)[:1200])
