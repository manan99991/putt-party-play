n=60
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def X(names,label,tool,t=14): print('\n=====',label); kill(); share(names); time.sleep(5); far(tool); time.sleep(t); shot(label)

def vid(f,tab,btn,tag,ext='mp4',lim=240,pre=None):
    try:
        sh(f'run-as {PKG} sh -c "rm -rf cache/video-made cache/video-steps cache/out"'); kill(); share([f]); time.sleep(6); far('Trim or shrink'); time.sleep(9)
        r=ui(False)
        if tab and not tap(tab,s=6): print('##',tag,'NO TAB',r[:400]); return
        time.sleep(2)
        if pre: far(pre,5); time.sleep(1)
        t=time.time()
        if not far(btn,8): print('##',tag,'NO BUTTON',ui(False)[-500:]); shot(tag); return
        while time.time()-t<lim:
            time.sleep(3); r=ui(False)
            if 'Working' not in r and ' left' not in r and time.time()-t>5: break
        print('##',tag,f,int(time.time()-t),'s',r[-330:].replace('\n',' ')); shot(tag); last(ext,tag+'.'+ext,6)
    except Exception as e: print('##',tag,'ERR',repr(e)[:200])

for k,f in enumerate(['bad cut.mp4','bad no index.mp4','bad middle.mp4','bad zero end.mp4']): vid(f,'Speed','Change speed',f'b{k}',pre='2x faster',lim=120)
for k,f in enumerate(['odd silent.mp4','odd late sound.mp4','odd short sound.mp4','odd uneven.mp4','odd size.mp4','odd turned.mp4','odd hevc.mp4','odd two sounds.mp4','odd tiny.mp4']): vid(f,'Speed','Change speed',f'o{k}',pre='2x faster',lim=150)
print(crashed())
