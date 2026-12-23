def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
n=930
go('qr','Scan a QR code'); print('denied',deny()); time.sleep(2); shot('qr-denied'); ui()
go('duplicates','Free up space'); shot('fs'); 
for w in ['Allow','Scan','Look','Start','Find']:
    if has(w): tap(w); break
time.sleep(3); shot('fs1'); ui(); print('denied',deny()); time.sleep(3); shot('fs-denied'); ui()
go('medicine','Medicine reminders'); 
go('level','Level and compass'); go('record','Record and transcribe'); tap('Record',i=1,s=5); time.sleep(3); shot('rec1'); ui(); print(deny()); time.sleep(2); shot('rec-den'); ui()
