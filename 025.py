if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
n=10
kill(); share(['VID_beach.mp4']); time.sleep(5); shot('pro-v'); ui(); kill(); share(['holiday 01.jpg']); time.sleep(5); shot('pro-p'); ui(); T(['VID_beach.mp4'],'lock','Trim or shrink')
for fs in (1.3,2.0):
    sh(f'settings put system font_scale {fs}'); time.sleep(2); app(); shot(f'big{fs}'); ui(); kill(); share(['IMG_2041.jpg','IMG_2044.jpg']); time.sleep(20); shot(f'bigs{fs}')
sh('settings put system font_scale 1.0')
