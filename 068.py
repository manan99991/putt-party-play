n=160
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
put('materials straight.jpg','materials one degree.jpg',to='DCIM/Camera')
for k,f in enumerate(['materials straight.jpg','materials one degree.jpg']):
    kill(); share([f]); time.sleep(6); far('Copy a table') or far('Copy it'); wait(['Text that was read'],90); r=ui(False); print('OPENS ON',re.findall(r'\{(\w+), selected\}',r)); 
    if '{Table, selected}' not in r: tap('Table',s=4); time.sleep(3)
    far('Save as Excel',5); time.sleep(6); grab('xlsx',f'ct{k}.xlsx',1)
# the long text read aloud, from the share list
kill(); share(['long.txt']); time.sleep(6); far('Read it aloud, listen later'); time.sleep(4); k=0
while k<60 and not [x for x in find('Run') if x['t']=='Run' and x['b'][3]<1590]: d.swipe(360,1350,360,250,.08); time.sleep(.25); k+=1
print('SWIPES',k); b=[x for x in find('Run') if x['t']=='Run']
if b: b=b[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2)
t=time.time()
while time.time()-t<240:
    r=ui(False); tail=r[-500:]
    if 'Save or share' in tail or 'Save or share' in r or "couldn" in tail: break
    time.sleep(5)
print('READ ALOUD',int(time.time()-t)); 
for _ in range(3): d.swipe(360,1350,360,250,.08); time.sleep(.4)
shot('aloud'); r=ui(False); print(r[-900:]); outs(5); grab('wav','aloud.wav',5); grab('m4a','aloud.m4a',5); print(crashed())
