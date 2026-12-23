if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1500]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
n=10
def D(q,more=False):
    app(); tap('What do you need'); typ(q,True); time.sleep(1.5); tap('Build it for me',s=6); time.sleep(6); shot('d'); print('\n--',q,'\n   ',ui(False)[:1500])
D('take the password off a pdf and shrink it'); D('remove the background and put me on a beach'); D('join 3 pdfs, number the pages and lock with a password'); D('make this 40 page contract short and tell me what matters'); D('order me a pizza'); D('resize'); D('supprime le lieu de ma photo et mets-la en noir et blanc'); print(crashed())
