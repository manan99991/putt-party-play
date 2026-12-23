n=800
# 30 photos
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make one PDF',s=30); t=time.time()
for i in range(40):
    r=ui(False)
    if i%4==0: print(int(time.time()-t), r[r.find('Working'):][:120] if 'Working' in r else r[:260])
    if 'Save' in r and 'Working' not in r: break
    time.sleep(3)
print(int(time.time()-t)); shot('pdf30'); ui(); made(3)
f=sh(f'run-as {PKG} sh -c "find . -name \\"*.pdf\\" -mmin -3 | head -3"').split('\n')[0].strip(); print(f); f and pull(f,'thirty.pdf')
# leave + rotate mid job
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make them smaller',s=30); time.sleep(3); shot('sm1'); print(ui(False)[:300])
home(); time.sleep(8); print(sh('dumpsys notification --noredact | grep -A25 "pkg=com.tenzy" | grep -E "android.title|android.text|progress" | head')); shot('away')
sh('am start -n com.tenzy.toolkit/com.handytools.app.MainActivity'); time.sleep(3); shot('back'); print('BACK',ui(False)[:500])
d.set_orientation('left'); time.sleep(3); shot('rot'); print('ROT',ui(False)[:500]); d.set_orientation('natural'); time.sleep(3)
for i in range(30):
    r=ui(False)
    if 'Working' not in r: break
    time.sleep(3)
shot('sm2'); ui(); print(sh(f'run-as {PKG} sh -c "ls -la cache/out | tail -40"')); print(crashed())
