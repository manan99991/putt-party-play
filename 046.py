n=70
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
kill(); share(['IMG_2042.jpg']); time.sleep(5); far('Split a bill'); time.sleep(14); shot('split'); ui(); down(); ui(); shot('splitb')
kill(); share(['Screenshot_chat_1.png','Screenshot_chat_2.png','Screenshot_chat_3.png']); time.sleep(22); shot('chat0'); far('Join screenshots'); time.sleep(5); far('Stitch into one'); time.sleep(20); shot('stitched'); ui(); tap('Save & share',s=8); time.sleep(6); shot('st2'); ui(); print(sh(f'run-as {PKG} sh -c "find . -mmin -1 -size +50k -type f"')); last('png','chat.png',1)
kill(); share(['VID_upright.mov']); time.sleep(5); far('Trim or shrink'); time.sleep(18); far('Shrink under 10 MB'); 
for i in range(60):
    if 'Working' not in ui(False): break
    time.sleep(4)
time.sleep(3); shot('vidok'); ui(); last('mp4','small2.mp4',4)
