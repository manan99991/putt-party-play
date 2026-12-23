n=1040
fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count={fr//1024-60}',t=400)
kill(); share(['VID_beach.mp4']); time.sleep(5); tap('Trim or shrink'); time.sleep(8)
for k in range(3):
    fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill{k} bs=65536 count={max(0,fr-3000)//64}',t=200)
print(sh('df -k /data | tail -1')); tap('To MP4',s=5); time.sleep(1); shot('v0'); ui(); tap('Convert',s=5) or tap('Make',s=5); t=time.time()
while time.time()-t<120:
    r=ui(False); 
    if int(time.time()-t)%15<4: print(int(time.time()-t), r[-420:])
    if 'Save' in r or "couldn" in r.lower() or 'space' in r.lower() or 'storage' in r.lower(): break
    time.sleep(4)
shot('v1'); ui(); sh('rm /data/local/tmp/fill*'); print(sh('df -k /data | tail -1')); print(crashed())
# rotate while typing, closed by the phone
app(); tap('What do you need'); typ('fix or rewrite'); time.sleep(2); f=[x for x in find('Fix or rewrite text') if x['b'][1]>300]; b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(4)
d(className='android.widget.EditText').click(); time.sleep(1); typ('their going too the shop tomorow and i seen it'); time.sleep(1); d.set_orientation('left'); time.sleep(3); shot('rotxt'); print('TYPING KEPT', has('tomorow')); d.set_orientation('natural'); time.sleep(2)
home(); time.sleep(2); sh(f'am kill {PKG}'); time.sleep(2); print(sh(f'pidof {PKG}')); sh('am start -n com.tenzy.toolkit/com.handytools.app.MainActivity'); time.sleep(5); shot('killed'); print('AFTER THE PHONE CLOSED IT', has('tomorow')); ui()
