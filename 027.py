n=930
def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(1.5); d.press('back'); time.sleep(1); tap(name,i=1 if q.lower() in name.lower() and has(q) and find(name)[0]['t'].lower()==q.lower() else 0); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
go('qr','Scan a QR code'); print('denied',deny()); time.sleep(2); shot('qr-denied'); ui()
go('duplicates','Free up space'); shot('fs'); 
for w in ['Allow','Scan','Look','Start','Find']:
    if has(w): tap(w); break
time.sleep(3); shot('fs1'); ui(); print('denied',deny()); time.sleep(3); shot('fs-denied'); ui()
go('medicine','Medicine reminders'); 
go('level','Level and compass'); go('record','Record and transcribe'); tap('Record',i=1,s=5); time.sleep(3); shot('rec1'); ui(); print(deny()); time.sleep(2); shot('rec-den'); ui()
