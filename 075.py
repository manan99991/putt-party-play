if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
n=10
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def X(names,label,tool,t=14): print('\n=====',label); kill(); share(names); time.sleep(5); far(tool); time.sleep(t); shot(label)

S=['place.jpg', 'plain.jpg', 'motion.jpg', 'film place.mov', 'film plain.mp4', 'film slow.mp4']
def st(): 
    print(sh(f'dumpsys package {PKG} | grep -E "(MEDIA_IMAGES|MEDIA_VIDEO|MEDIA_LOCATION|VISUAL).*granted"'))
    for k in ('images/media','video/media'): print(sh(f'content query --uri content://media/external/{k} --projection _display_name:_size:datetaken:relative_path:is_favorite | grep -E "place|plain|motion|slow|tenzy"'))
globals()['st']=st
st()
go('shrink photos','Shrink big photos'); shot('sp'); go('shrink videos','Shrink'); shot('sv')
