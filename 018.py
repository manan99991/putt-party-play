n=960
sh('svc wifi disable; svc data disable'); time.sleep(3)
go('translate','Translate anything'); tap('Translate',i=1); t=time.time(); last=''
while time.time()-t<100:
    r=ui(False)
    if r!=last: print(int(time.time()-t), r[r.find('Spanish |')+9:][:200]); last=r
    time.sleep(3)
shot('troff')
go('scan','Scan a document'); tap('Library',s=5); time.sleep(3); shot('lib'); ui(); back()
sh('svc wifi enable; svc data enable')
