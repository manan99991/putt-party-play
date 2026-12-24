n=30
go('shrink photos','Shrink big photos'); far('Find big photos'); time.sleep(3); shot('ask1'); print('ASK1',ui(False)[:500]); tap('Allow all',s=6); time.sleep(4); shot('ask2'); print('ASK2',ui(False)[:600])
if has('Allow') and not has('Shrink'): pass
st(); time.sleep(40); shot('found'); print('FOUND',ui(False)[:1800]); down(); print(ui(False)[:1200])
