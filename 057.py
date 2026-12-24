def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def R(q,f,ext,out,secs=20):
    kill(); app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); r=ui(False); p=re.sub(r'\{(Change|Remove): [^}]*\} \| (Change|Remove) \| ','',r[r.find('This will'):]); print('\n##RUN',q,'\nPLAN',p[:330])
    far('Build it'); time.sleep(5); b=ui(False); name=b.split(' | ')[1]; print('NAME',name); kill()
    share([f] if isinstance(f,str) else f); time.sleep(6); far(name); time.sleep(3)
    t=time.time()
    while time.time()-t<secs*6:
        r=ui(False)
        if ('Save' in r or 'Share' in r) and 'Working' not in r and time.time()-t>secs/2: break
        time.sleep(3)
    shot('run'); print('RESULT',ui(False)[:420]); print(sh(f'run-as {PKG} sh -c "find . -mmin -2 -type f -size +4k | grep -v -E \\"arrived|databases|prefs|code_cache|profile\\""')[-600:]); last(ext,out,2)
n=130
for q in ['take my voice note and make it a pdf','make my photo a cartoon and send it by email']:
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); tap('See the steps instead'); time.sleep(4); shot('steps'); print('\n##STEPS',q,ui(False)[:700])
q='open my pdf without the password from now on'; app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); tap('Take the password off',i=0); time.sleep(4); print('\n##ASKED',ui(False)[:500]); shot('asked')
R('make my photo black and white and shrink it to 200 KB','IMG_2042.jpg','jpg','bw2.jpg')
R('shrink this photo under 200 KB','IMG_2044.jpg','jpg','s200.jpg')
R('take out the location and make this photo smaller than 100 KB','holiday 03.jpg','jpg','s100.jpg')
