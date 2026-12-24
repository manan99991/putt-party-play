n=760
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False


kill(); share(['Lease agreement.pdf']); time.sleep(5); far('Lock a PDF'); time.sleep(6); shot('lock'); print('LOCK',[ (x['d'],x['ck']) for x in nodes() if 'Watermark every' in (x['d'] or '')], ui(False)[:300])
sp.Popen("adb shell 'for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do timeout 230 sh -c \"while :; do :; done\" & done; wait' >/dev/null 2>&1",shell=True); time.sleep(3)
kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg']); wait(['4 photos'],60); t=time.time(); l=''
while time.time()-t<210:
    r=ui(False); k=' / '.join(re.findall(r'Looking[^|]*|Reading photo[^|]*|About[^|]*left|Read \d[^|]*|ouldn[^|]*|Try again|left out[^|]*',r))
    if k!=l: print(int(time.time()-t),k); l=k
    if 'Looking' not in r and 'Reading photo' not in r: break
    time.sleep(4)
shot('slow'); ui()
