n=230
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
r=ui(False)
for _ in range(3): down(); r+=' ## '+ui(False)
print('ANY WORD OF IT', re.findall(r'[^|]*(?:minute|first|long|only|cut)[^|]*',r)[:8]); 
# the ready page for reading aloud with a long text, and Fix or rewrite text, pasted as a person would
L=open('/tmp/in/files/long.txt').read()
for q,name in [('read it aloud','Read it aloud'),('fix or rewrite','Fix or rewrite text')]:
    go(q,name); d.set_clipboard(L); tap('Paste',s=6); time.sleep(5); r=ui(False); shot('p'); print('PASTED',name,'ZEBRA' in r,len(r),re.findall(r'[^|]*(?:minute|words|letters|first|too long|only)[^|]*',r)[:6]); print(r[-500:])
# an evening event in Chicago's time
sh('cmd alarm set-timezone America/Chicago; setprop persist.sys.timezone America/Chicago'); time.sleep(3); B('evt','turn a poster into a calendar event',['poster.jpg'],['ics']); sh('cmd alarm set-timezone Etc/UTC')
