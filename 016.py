n=930
sh('svc wifi disable; svc data disable'); time.sleep(3)
def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(1.5); d.press('back'); time.sleep(1); f=[x for x in find(name)]; tap(name,i=len([1 for x in f if x['t'].lower()==q.lower()])); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
go('translate','Translate anything'); tap('Translate',i=1); time.sleep(5); ui(); shot('tr2'); tap('Download'); time.sleep(8); ui(); shot('tr3')
go('internet','Test my internet',10); go('scan','Scan a document'); go('watch','Watch a price')
sh('svc wifi enable; svc data enable')
