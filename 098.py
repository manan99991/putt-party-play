if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
FILMS=[f for f in os.listdir(IN+'/files') if re.match('(bad|odd|cut|good)',f)]
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
n=10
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

globals().update(far=far,vid=vid)
print(ui(False)[:300])
C='cut away.mov'
vid(C,'Mute','Remove the sound','c-mute'); vid(C,'To MP4','Convert to MP4','c-mp4'); vid(C,'Audio only','Save the audio','c-audio','m4a'); vid(C,'Speed','Change speed','c-2x',pre='2x faster'); vid(C,'Trim','Trim','c-trim')
vid(C,'GIF','Make a GIF','c-gif','gif'); print(crashed())
