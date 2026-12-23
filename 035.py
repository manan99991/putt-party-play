def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=160
app(); tap('My stuff'); tap('Set an autorun'); time.sleep(3); tap('New receipts into my expense sheet'); time.sleep(2); tap('Test run'); time.sleep(4); shot('tr0'); ui()
for w in ['Allow all','Allow','Continue']:
    if has(w): tap(w,s=4); time.sleep(3); shot('p'); ui(); 
t=time.time()
while time.time()-t<150:
    r=ui(False); m=re.findall(r'[^|]*(?:Looking|looked|found|Found|left|receipt)[^|]*',r)[:5]
    if int(time.time()-t)%20<4: print(int(time.time()-t),m)
    time.sleep(4)
shot('tr1'); ui()
go('duplicates','Free up space'); tap('Scan photos',s=6); time.sleep(40); shot('dup'); ui(); down(); shot('dup2'); ui()
