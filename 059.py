if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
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
X(['Screenshot_20261201-094100.png'],'tbl','Copy a table',22); far('Save as Excel'); time.sleep(5); shot('tblx'); last('xlsx','table.xlsx',1)
X(['IMG_2042.jpg'],'keep','Keep it as a receipt'); print(ui(False)[:260]); X(['IMG_2043.jpg'],'keepinr','Keep it as a receipt'); print(ui(False)[:260]); X(['blurry.jpg'],'blur','Keep it as a receipt'); print(ui(False)[:260])
X(['IMG_2042.jpg'],'split','Split a bill'); down(); print(ui(False)[:900])
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(5); far('Make one PDF'); wait(['30 pages'],120); time.sleep(3); shot('pdf30'); print(ui(False)[:300]); last('pdf','thirty.pdf',3)
kill(); share(['Screenshot_chat_1.png','Screenshot_chat_2.png','Screenshot_chat_3.png']); time.sleep(22); far('Join screenshots'); time.sleep(5); far('Stitch into one'); time.sleep(20); shot('stitched'); print(ui(False)[:300])
