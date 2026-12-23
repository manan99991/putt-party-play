n=10
kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg']); t=time.time(); l=''
while time.time()-t<200:
    r=ui(False); k=' / '.join(re.findall(r'Looking[^|]*|Reading photo[^|]*|About[^|]*left|Read \d[^|]*|ouldn[^|]*|Try again|left out[^|]*',r))
    if k!=l: print(int(time.time()-t),k); l=k
    if 'Looking' not in r and 'Reading photo' not in r: break
    time.sleep(4)
shot('slow'); ui()
sp.run("timeout 20 adb shell 'for p in 7518 7519 7520 7521 7522 7523 7524 7525 7526 7527 7528 7529 7530 7531 7532 7533; do kill -9 $p; done'",shell=True); print(sp.getoutput('timeout 20 adb shell "ps -A -o NAME,PCPU --sort=-%cpu | head -4"'))
