n=60
kill(); share(['qr on the wall.jpg']); time.sleep(4); tap('Read its QR code',s=60); time.sleep(10); shot('qr1'); ui(); down(); ui()
# internet off, a language that isn't on the phone
sh('svc wifi disable; svc data disable'); time.sleep(3); go('translate','Translate anything'); down(.1); tap('Translate',i=1); t=time.time(); l=''
while time.time()-t<75:
    r=ui(False); k=r[r.find('| To |'):][:230]
    if k!=l: print(int(time.time()-t),k); l=k
    time.sleep(3)
shot('troff'); sh('svc wifi enable; svc data enable')
