n=400
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
T(['Kunden.csv'],'csv-tidy','Sum up long text',10)
app(); tap('Speak'); time.sleep(2); shot('speak'); ui(); back()
app(); tap('What do you need'); time.sleep(1); shot('ask'); ui()
for q in ['make photo smaller','my kid lost the remote','password','xyzzy blorp','quiero firmar un pdf']:
    typ(q,True); time.sleep(3); shot('q'); print('\n--',q); ui()
