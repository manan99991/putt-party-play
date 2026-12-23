n=20
sp.Popen("adb shell 'for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do timeout 230 sh -c \"while :; do :; done\" & done; wait' >/dev/null 2>&1",shell=True); time.sleep(3)
kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg']); wait(['4 photos'],60); t=time.time(); l=''
while time.time()-t<210:
    r=ui(False); k=' / '.join(re.findall(r'Looking[^|]*|Reading photo[^|]*|About[^|]*left|Read \d[^|]*|ouldn[^|]*|Try again|left out[^|]*',r))
    if k!=l: print(int(time.time()-t),k); l=k
    if 'Looking' not in r and 'Reading photo' not in r: break
    time.sleep(4)
shot('slow'); ui()
