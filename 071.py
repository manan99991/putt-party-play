n=260
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def bottom(name,m=60):
    k=0
    while k<m and not [x for x in find(name) if x['t']==name and x['b'][3]<1590 and x['b'][1]>60]: d.swipe(360,1350,360,250,.08); time.sleep(.25); k+=1
    x=[x for x in find(name) if x['t']==name]; print(name,'after swipes',k,bool(x)); return x and x[0]['b']
L=open('/tmp/in/files/long.txt').read()
go('fix or rewrite','Fix or rewrite text'); d.set_clipboard(L); tap('Paste',s=6); time.sleep(3)
b=bottom('Rewrite'); b and d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(2); r=ui(False); w=[x['t'] for x in nodes() if x['k'] or x['c']=='Button'][-12:]; print(w, r[-300:]); shot('fr')
for nm in ('Rewrite it','Rewrite','Rewrite clearly','Rewrite my text'):
    x=[y for y in find(nm) if y['t']==nm and y['b'][3]<1590]
    if x: b=x[-1]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); print('pressed',nm); break
time.sleep(25); b=bottom('Copy',90); 
if b: d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(2); x=d.clipboard or ''; print('CLIP',len(x),'ZEBRA' in x,len(re.findall('Sentence \\d+',x)),x[-120:])
shot('fr2'); print(ui(False)[-600:])
go('read it aloud','Read it aloud'); d.set_clipboard(L); tap('Paste or link',s=6); time.sleep(4); shot('ra')
for nm in ('Read it aloud','Listen','Read aloud','Play','Save as audio','Save the sound'):
    x=[y for y in nodes() if y['t']==nm and y['b'][1]>200]; print(nm,[(y['b'][1]) for y in x][:3])
for _ in range(40): d.swipe(360,1350,360,250,.08); time.sleep(.2)
shot('ra2'); print(ui(False)[-900:])
