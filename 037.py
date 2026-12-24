n=40
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def look(t,x=900): time.sleep(2); shot(t); print('\n##',t,ui(False)[:x])
# picks a photo from Home, as a person does
app(); tap('Photo',s=8); time.sleep(3); f=[x for x in find('Photo taken')]; b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1); tap('Add',s=3) or tap('Done',s=3); time.sleep(6); look('picked',1500)
app(); tap('Save spot',s=6); tap('Allow location',s=5); time.sleep(3); look('locask',500); tap('While using the app',s=5); time.sleep(4); look('spot2'); tap('Drop',s=4) or tap('Save',s=4); time.sleep(3); look('spot3')
go('qr code','Make a QR code'); 
go('timer','Timer'); go('split a bill','Split a bill'); go('unit','Convert'); go('invoice','Invoices'); 
go('notes','Notes from a meeting')
app(); tap('What do you need'); typ('make my photo smaller',True); time.sleep(2); look('typed',700); tap('Build it for me'); time.sleep(7); look('plan'); far('Build it'); time.sleep(4); look('built')
app(); tap('What do you need'); typ('fly me to the moon',True); time.sleep(2); tap('Build it for me'); time.sleep(7); look('nothing')
print(crashed())
