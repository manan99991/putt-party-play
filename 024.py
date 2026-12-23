def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=230
back(); back(); kill(); go('qr code','Scan a QR code'); time.sleep(1); tap('Scan from image'); time.sleep(4)
b=[x['b'] for x in nodes() if 'Photo taken' in (x['d'] or '')]; print(len(b)); shot('pick'); down(); down(); down(); down(); shot('pick2')
