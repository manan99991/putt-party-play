n=130
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def outs(m=3): print('FILES',sh(f'run-as {PKG} sh -c "find . -mmin -{m} -type f -size +0 | grep -v -E \\"arrived|databases|prefs|code_cache|profile|mlkit|history|datastore\\""')[-900:])
def grab(ext,name,m=3):
    f=[x.strip() for x in sh(f'run-as {PKG} sh -c "find ./cache ./files -name \\"*.{ext}\\" -mmin -{m} | grep -v -E \\"arrived|history\\""').split('\n') if x.strip()]; print(ext,f[-4:]); f and pull(f[-1],name)
def scr(x): return ui(False)[:x]
def upto(words,secs):
    t=time.time(); l=''
    while time.time()-t<secs:
        r=ui(False); m=' / '.join(re.findall(r'[^|]*(?:Working|left|%|of \d+)[^|]*',r)[:3])
        if m!=l and int(time.time()-t)%20<5: print(int(time.time()-t),m[:140]); l=m
        if any(w in r for w in words) and 'Working' not in r and time.time()-t>6: return r
        time.sleep(4)
    return ui(False)
kill(); share(['materials.jpg']); time.sleep(6); far('Copy a table') or far('Copy it'); wait(['Text that was read'],90); tap('Table',i=0,s=4) ; time.sleep(3); shot('ctt'); print('TABLE CHIP',scr(1100)); far('Save as Excel',5); time.sleep(6); outs(2); grab('xlsx','ct.xlsx',2)
kill(); share(['long.txt']); time.sleep(6); far('Tidy and rewrite a message'); time.sleep(4); t=time.time()
k=0
while k<60 and not [x for x in find('Run') if x['t']=='Run' and x['b'][3]<1590]: d.swipe(360,1350,360,250,.08); time.sleep(.25); k+=1
print('SWIPES TO REACH RUN',k); shot('run'); b=[x for x in find('Run') if x['t']=='Run'];
if b: b=b[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2)
time.sleep(20); r=ui(False); print('AFTER',len(r)); shot('after')
k=0
while k<120 and not [x for x in find('Copy') if x['t']=='Copy' and x['b'][3]<1590]: d.swipe(360,1350,360,250,.08); time.sleep(.25); k+=1
print('SWIPES TO REACH COPY',k); shot('copy'); c=[x for x in find('Copy') if x['t']=='Copy']
if c: b=c[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(2); x=d.clipboard or ''; print('CLIP',len(x),'ZEBRA' in x,x[-160:]); open(f'{OUT}/{now}/rewrite.txt','w').write(x)
