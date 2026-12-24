n=200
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
kill(); share(['forty minutes.m4a']); time.sleep(8); print(scr(900)); far('Change your voice'); time.sleep(8); shot('vc0'); print('VOICE',scr(900))
tap('Robot',s=8); time.sleep(3); shot('vc1'); print(scr(700))
for w in ['Change the voice','Make it','Apply','Change it','Convert','Save']:
    if [x for x in find(w) if x['t']==w]: print('TAPPED',w); tap(w); break
t=time.time(); l=''
while time.time()-t<900:
    r=ui(False); m=' / '.join(re.findall(r'[^|]*(?:Working|left|%)[^|]*',r)[:3])
    if m!=l and int(time.time()-t)%25<6: print(int(time.time()-t),m[:140]); l=m
    if time.time()-t>10 and 'Working' not in r and ('Share' in r or 'Save' in r) and 'left' not in r: break
    time.sleep(4)
shot('vc2'); print('DONE AT',int(time.time()-t),scr(1000)); outs(7)
for x in ('m4a','mp3','wav'): grab(x,'voice.'+x,7)
print(crashed())

grab('m4a','voice.m4a',12); grab('wav','voice.wav',12)
