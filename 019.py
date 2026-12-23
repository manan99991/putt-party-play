n=1000
sh('svc wifi disable; svc data disable'); time.sleep(3)
go('translate','Translate anything'); print(tap('Spanish')); time.sleep(2); shot('langs'); tap('French',s=20); time.sleep(1); tap('Translate',i=1); t=time.time(); last=''
while time.time()-t<90:
    r=ui(False)
    if r!=last: print(int(time.time()-t), r[r.find('| To |'):][:260]); last=r
    time.sleep(4)
shot('troff'); sh('svc wifi enable; svc data enable')
print(sh('df /data | tail -1'))
