n=1100
(open('/tmp/x','w').write(''))
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
def last(ext,name,m=2):
    f=[x for x in sh(f'run-as {PKG} sh -c "find . -name \\"*.{ext}\\" -mmin -{m} | grep -v arrived"').split('\n') if x.strip()]; print(f[:6]); f and pull(f[-1].strip(),name)
T(['VID_upright.mov'],'vid','Trim or shrink',30); tap('Shrink under'); t=time.time()
for i in range(40):
    r=ui(False)
    if i%4==0: print(int(time.time()-t), re.findall(r'[^|]*(?:left|%|Working|Shrinking)[^|]*',r)[:4])
    if 'Save' in r: break
    time.sleep(4)
shot('vid-done'); ui(); last('mp4','small.mp4',4)
T(['holiday 05.jpg'],'fit','Fit under a size limit',4); tap('200 KB'); tap('Shrink',s=5) or tap('Make it fit',s=5) or tap('Fit it',s=5); time.sleep(8); shot('fit2'); down(); ui(); last('jpg','fit.jpg',1)
T(['anna portrait.jpg'],'face','Hide faces and location',14); tap('Save'); time.sleep(4); shot('face2'); ui(); last('jpg','face.jpg',1)
T(['blurry.jpg'],'blur','Keep it as a receipt',12)
