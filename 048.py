n=60
kill(); share(['Lease agreement.pdf']); time.sleep(5); far('Lock a PDF'); time.sleep(6); shot('lock'); ui()
# a very slow phone
sh('for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do (while :; do :; done) >/dev/null 2>&1 & done; sleep 1; echo busy')
kill(); share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg']); t=time.time(); l=''
while time.time()-t<240:
    r=ui(False); k=' / '.join(re.findall(r'Looking[^|]*|Reading photo[^|]*|About[^|]*left|Read \d[^|]*|couldn[^|]*|Try again',r))
    if k!=l: print(int(time.time()-t),k); l=k
    if 'Looking' not in r and 'Reading photo' not in r: break
    time.sleep(4)
shot('slow'); ui(); sh('pkill -u shell sh'); print(crashed())
