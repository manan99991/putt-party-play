n=70
far('Keep 2 smaller copies',4); time.sleep(6); shot('sysask'); print('SYSTEM',ui(False)[:500]); 
[tap(w,s=4) for w in ('Move to trash','Allow') if has(w)][:1]; time.sleep(5); shot('after'); print('AFTER',ui(False)[:900]); st()
print(sh('ls -la /sdcard/DCIM/Camera | grep -iE "place|plain|motion|trash"'))
def getall(tag):
    for f in [x for x in sh('ls -a /sdcard/DCIM/Camera').split('\n')]:
        f=f.strip()
        if re.search('place|plain',f) and f.endswith('.jpg') and 'trashed' not in f: adb('pull',f'/sdcard/DCIM/Camera/{f}',f'{OUT}/{now}/{tag}-{f}'); print('got',f)
globals()['getall']=getall; getall('on')
