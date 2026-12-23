def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=230
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
def last(ext,name,m=2):
    f=[x for x in sh(f'run-as {PKG} sh -c "find . -name \\"*.{ext}\\" -mmin -{m} | grep -v arrived"').split('\n') if x.strip()]; print(f[:6]); f and pull(f[-1].strip(),name)
# save my own tool, run it, find it again
app(); tap('What do you need'); typ('shrink my photo to 200 KB and take out the location'); time.sleep(1); tap('Build it for me'); time.sleep(5); 
for _ in range(4): down()
shot('own0'); tap('Save'); time.sleep(3); shot('own1'); ui()
kill(); app(); tap('My stuff'); time.sleep(2); shot('own2'); ui()
kill(); share(['holiday 05.jpg']); time.sleep(5); 
for _ in range(9): down()
shot('own3'); ui()
T(['VID_beach.mp4'],'gif','Trim or shrink',14); tap('GIF'); time.sleep(2); shot('gif1'); ui(); 
for w in ['Make the GIF','Make GIF','Make a GIF','Create GIF']:
    if has(w): tap(w); break
time.sleep(40); shot('gif2'); ui(); last('gif','x.gif',2)
T(['Lease agreement.pdf'],'topics','PDF to photos or text',10)
