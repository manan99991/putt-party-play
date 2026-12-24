
n=120
sh('rm "/sdcard/DCIM/Camera/place (1).jpg" "/sdcard/DCIM/Camera/plain (1).jpg"'); put('place.jpg','plain.jpg',to='DCIM/Camera'); 
def st():
    print(sh(f'dumpsys package {PKG} | grep -E "(MEDIA_VIDEO|MEDIA_IMAGES|MEDIA_LOCATION).*granted"')); print(sh('content query --uri content://media/external/images/media --projection _display_name:_size | grep -E "place|plain"')); print(sh('ls -la /sdcard/DCIM/Camera | grep -iE "place|plain|shore|trash"'))
sh(f'pm revoke {PKG} android.permission.ACCESS_MEDIA_LOCATION; pm set-permission-flags {PKG} android.permission.ACCESS_MEDIA_LOCATION user-set user-fixed'); time.sleep(2); st()
r=V('photos','Find big photos','poff',400); print(sh(f'dumpsys package {PKG} | grep -E "MEDIA_LOCATION.*granted"'))
m=re.search(r'(Keep \d+ smaller cop\w+|Keep the smaller copy)',r); print(m and m[1])
if m: far(m[1]); time.sleep(6); print('SYSTEM',ui(False)[:300]); tap('Allow',s=4); time.sleep(6)
st(); getall('off')
r=V('videos','Find big videos','voff',400); st(); print(crashed())
