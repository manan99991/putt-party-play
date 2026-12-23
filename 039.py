if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
n=10
T(['Bank letter (locked).pdf'],'locked-open','Open'); T(['empty.pdf'],'empty','Open'); kill(); share(['empty.pdf']); time.sleep(4); shot('empty0'); ui()
kill(); share(['Screenshot_20261201-094100.png']); time.sleep(14); shot('tbl'); ui()
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make one PDF',s=30); wait(['30 pages'],90); time.sleep(3); shot('pdf30'); ui(); last('pdf','thirty.pdf',4)
