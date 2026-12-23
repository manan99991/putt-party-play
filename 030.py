n=1000
# full storage
print(sh('df -k /data | tail -1')); fr=int(sh('df -k /data | tail -1').split()[3]); 
sh(f'dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count={fr//1024-60}',t=400); print(sh('df -k /data | tail -1'))
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(6); shot('full0'); ui(); tap('Make one PDF',s=30)
t=time.time()
while time.time()-t<90:
    r=ui(False)
    if 'Working' not in r: break
    time.sleep(4)
time.sleep(6); shot('full1'); ui(); print(sh('df -k /data | tail -1'))
kill(); share(['VID_beach.mp4']); time.sleep(5); shot('full2'); ui(); tap('Trim or shrink'); time.sleep(8); shot('full3'); ui()
sh('rm /data/local/tmp/fill'); print(sh('df -k /data | tail -1')); print(crashed())
