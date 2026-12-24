def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
n=100
for q in ['give me the words from this photo in french','sum up this web page and email it to me']:
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me'); time.sleep(8); tap('See the steps instead'); time.sleep(4); shot('steps'); print('\n##STEPS',q,ui(False)[:800])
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
R("shrink this photo so it's under 300 KB",'IMG_2041.jpg','jpg','r300.jpg')
R('make this photo look like a pencil sketch','anna portrait.jpg','jpg','sketch.jpg')
R('keep only pages 2 and 3 of this pdf','Lease agreement.pdf','pdf','p23.pdf')
R('keep only the first 5 seconds of my video and take the sound out','VID_beach.mp4','mp4','v5.mp4',40)
R('convierte esta foto a png y quítale la ubicación','holiday 02.jpg','png','loc.png')
R('make my photo black and white and shrink it to 200 KB','IMG_2044.jpg','jpg','bw.jpg')
R('Drehe das Video und mach es kleiner als 8 MB','VID_beach.mp4','mp4','rot.mp4',60)
R('hide the faces but leave the text alone','anna portrait.jpg','jpg','faces.jpg')
