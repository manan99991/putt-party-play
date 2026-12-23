if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
n=10
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make one PDF',s=30); wait(['30 pages'],120); time.sleep(3); shot('pdf30'); ui(); last('pdf','thirty.pdf',4); print(crashed())
def D(q):
    app(); tap('What do you need'); typ(q,True); time.sleep(1.5); tap('Build it for me',s=6); time.sleep(6); r=ui(False); shot('d'); print('\n--',q,'\n   ',r[:1100])
D('take the password off a pdf and shrink it'); D('remove the background and put me on a beach'); D('join 3 pdfs, number the pages and lock with a password'); D('fix the grammar but don\'t change my words')
kill(); share(['Bank letter (locked).pdf']); time.sleep(4); print(ui(False)[:200])
