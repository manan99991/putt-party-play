def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def X(names,label,tool,t=14): print('\n=====',label); kill(); share(names); time.sleep(5); far(tool); time.sleep(t); shot(label)
n=60
kill(); share(['VID_upright.mov']); time.sleep(5); far('Trim or shrink'); time.sleep(16); far('Shrink under 10 MB')
for i in range(70):
    if 'Working' not in ui(False): break
    time.sleep(4)
time.sleep(3); shot('vidok'); last('mp4','small.mp4',4)
X(['Bank letter (locked).pdf'],'lk','Open',5); d(className='android.widget.EditText').click(); typ('tenzy123'); far('Open it'); time.sleep(5); shot('lk-ok'); print(ui(False)[-200:])
kill(); share(['empty.pdf']); time.sleep(5); print(ui(False)[:200])
sh(f'pm grant {PKG} android.permission.READ_MEDIA_IMAGES'); go('duplicates','Free up space'); far('Scan photos'); time.sleep(45); shot('dup'); print(ui(False)[:400])
kill(); share(['VID_beach.mp4']); time.sleep(5); far('Trim or shrink'); time.sleep(14)
fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count={fr//1024-60}',t=400)
for k in range(3):
    fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill{k} bs=65536 count={max(0,fr-3000)//64}',t=200)
far('To MP4'); far('Convert to MP4'); time.sleep(12); shot('full'); print(ui(False)[-420:]); sh('rm /data/local/tmp/fill*'); print(crashed())
