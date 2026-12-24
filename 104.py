n=700
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False

def R(k,q,f,ext,secs=20):
    kill(); sh(f'pm clear {PKG}'); app(); time.sleep(3); tap('Skip',s=6); time.sleep(2)
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); r=ui(False)
    if 'See the steps instead' in r: tap('See the steps instead'); time.sleep(3); r=ui(False)
    p=re.sub(r'\{(Change|Remove): [^}]*\} \| (Change|Remove) \| ','',r[r.find('This will'):]); print(f'\n## {k} PLAN',p[:360])
    if 'This will' not in r: return
    far('Build it'); time.sleep(5); b=ui(False).split(' | ')
    if 'This will:' in b: print('WAITS'); return
    name=b[1]; print('NAME',name); kill(); share([f]); time.sleep(6); far(name); time.sleep(3); t=time.time()
    while time.time()-t<secs*8:
        r=ui(False)
        if ('Save' in r or 'Share' in r) and 'Working' not in r and time.time()-t>secs/2: break
        time.sleep(3)
    shot(f'r{k}'); print('RESULT',ui(False)[:500]); last(ext,f'r{k}.{ext}',3)
R(1,'make my photo black and white and shrink it to 200 KB','IMG_2044.jpg','jpg',15)
R(2,'make my photo black and white and shrink it to 200 KB','IMG_2042.jpg','jpg',15)
for q in ['shrink this photo under 300 KB','shrink this photo under 200 KB']:
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); far('Build it'); time.sleep(5); print('NAME',ui(False).split(' | ')[1])
for q in ['take the password off a pdf and shrink it','remove the background and put me on a beach','join 3 pdfs, number the pages and lock with a password','call mum at 6','order me a pizza']:
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me',s=6); time.sleep(8); shot('d'); print('\n--',q,ui(False)[:520])
kill(); share(['Screenshot_20261201-094100.png']); time.sleep(12); r=[w for w in ui(False).split(' | ')]; print('TABLE',r[:30])
print(crashed())
