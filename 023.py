def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=160
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
sh(f'pm grant {PKG} android.permission.CAMERA')
T(['Lease agreement.pdf'],'sign','Sign a PDF',10); down(); ui(); shot('sign2')
T(['Lease agreement.pdf'],'lock','Lock a PDF',6)
T(['holiday 01.jpg','holiday 02.jpg','holiday 03.jpg'],'coll','Make a collage',10)
go('scan a qr','Scan a QR code'); shot('qr'); tap('Scan from image'); time.sleep(3); shot('pick'); print([ (x['d'],x['b']) for x in nodes() if 'Photo taken' in (x['d'] or '')][:3])
