def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=930
sh('svc wifi disable; svc data disable'); time.sleep(3)
go('translate','Translate anything'); tap('Translate',i=1); time.sleep(5); ui(); shot('tr2'); tap('Download'); time.sleep(8); ui(); shot('tr3')
go('internet','Test my internet',10); go('scan','Scan a document'); go('watch','Watch a price')
sh('svc wifi enable; svc data enable')
