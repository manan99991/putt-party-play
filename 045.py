n=100
kill(); share(['VID_beach.mp4']); time.sleep(5); tap('Trim or shrink'); time.sleep(14)
fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count={fr//1024-60}',t=400)
for k in range(3):
    fr=int(sh('df -k /data | tail -1').split()[3]); sh(f'dd if=/dev/zero of=/data/local/tmp/fill{k} bs=65536 count={max(0,fr-3000)//64}',t=200)
print(sh('df -k /data | tail -1')); tap('To MP4',s=5); tap('Convert to MP4',s=5); time.sleep(12); shot('full'); ui(); kill()
share(['IMG_2041.jpg','IMG_2044.jpg']); time.sleep(20); shot('full2'); ui(); sh('rm /data/local/tmp/fill*'); print(sh('df -k /data | tail -1')); print(crashed())
