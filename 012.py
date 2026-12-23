sh('wm size 720x1600; wm density 280; settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0'); time.sleep(3)
print(sp.getoutput('nproc; top -bn1 | head -12')); print(sh('top -b -n1 -m 8 | tail -9'))
kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg'])
t0=time.time()
for i in range(30):
    r=ui(False); print(int(time.time()-t0), re.findall(r'Looking[^|]*\|[^|]*|Read \d[^|]*|isn.t a receipt[^|]*|aren.t[^|]*|Try again|No receipts[^|]*',r))
    if 'Read 3' in r or 'Read 4' in r or 'Looking' not in r: break
    time.sleep(3)
shot('x'); print(ui(False)[:1500]); print(sh('logcat -d -t 400 | grep -i -E "tenzy|handytools|mlkit|OutOfMem|barhopper" | tail -20'))
