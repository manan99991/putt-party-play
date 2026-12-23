kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg'])
for i in range(20):
    r=ui(False); print(i, re.findall(r'Looking[^|]*\|[^|]*|Read \d[^|]*|isn.t a receipt[^|]*|aren.t[^|]*|Try again|No receipts[^|]*',r))
    if 'Read 3' in r or 'Read 4' in r or 'Looking' not in r: break
    time.sleep(3)
shot('x'); print(ui(False)[:1500]); print(sh('logcat -d -t 400 | grep -i -E "tenzy|handytools|mlkit|OutOfMem|barhopper" | tail -20'))
