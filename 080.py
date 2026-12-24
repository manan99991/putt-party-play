n=100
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
kill(); share(['materials.jpg']); time.sleep(6); far('Copy a table') or far('Copy it'); wait(['Save as Excel'],90); time.sleep(1); shot('ct'); print('COPY A TABLE',scr(900)); far('Save as Excel'); time.sleep(6); shot('ctx'); print(scr(900)); outs(2); grab('xlsx','ct.xlsx',2)
kill(); share(['long.txt']); time.sleep(6); far('Tidy and rewrite a message'); time.sleep(3); shot('rw0'); print('RW',scr(500)); far('Run'); r=upto(['Copy','Save'],180); shot('rw'); print('REWRITE',len(r),r[:300],'...',r[-700:]); print('ZEBRA ON PAGE','ZEBRA' in r)
if far('Copy'): time.sleep(1.5); print('CLIP',len(d.clipboard or ''), 'ZEBRA' in (d.clipboard or ''), (d.clipboard or '')[-200:]); open(f'{OUT}/{now}/rewrite.txt','w').write(d.clipboard or '')
outs(4)
