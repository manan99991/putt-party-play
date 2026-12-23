if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
SET=9
Q=['make this picture small enough for a 1 MB upload and take out the location', 'clean up my scan and make it a pdf', 'take my voice note and make it a pdf', 'email me the text in this photo', 'take the background off and save as png', 'watermark every photo with DRAFT and make one pdf', 'get the first page of this pdf as its own pdf', 'mute my clip and speed it up', 'make my boomerang from this video', 'translate this text into japanese and make a pdf of it', 'hide the faces but leave the text alone', 'hide the text but leave the faces alone', "don't translate it, just read the text from the photo", 'open my pdf without the password from now on', "put a password on this pdf, don't shrink it", 'join my clips into one video and add captions', 'turn this list into a table and save it to my running list', 'rewrite this text so it sounds friendlier and text it', 'make a contact out of this email signature', 'get the links out of this pdf', 'make this photo exactly 1080 by 1080', 'put this event in my calendar from the poster', 'make my photo a cartoon and send it by email', 'where does the qr code in this photo go, is it dodgy', 'turn my photos into one moving gif', 'do my taxes', 'make my photo into a 3d print', 'change the voice in my recording to a robot', 'quítale el sonido a este vídeo y conviértelo en gif', 'pasa este pdf a texto', 'haz la foto en blanco y negro y mándala por correo', 'Nimm nur Seite 4 aus dem PDF', 'Übersetze den Text auf dem Foto ins Spanische', 'Mach die Gesichter auf dem Foto unkenntlich', 'fais un résumé de ce pdf en trois phrases', 'mets la photo en pdf et réduis-la', 'leggi ad alta voce questo testo in inglese', 'converte este áudio em texto e faz um pdf', '把这段录音转成文字并翻译成英文', 'この動画を短くして最初の5秒だけにして']
n=100*(SET-7)
def plan(r):
    i=r.find('This will:'); return r[i:]
for k,q in enumerate(Q,1):
    app(); tap('What do you need'); typ(q,True); time.sleep(2); before=ui(False)
    if not tap('Build it for me',s=5): shot(f'{k}'); print(f'\n## {k} {q}\nHOME',before[before.find(q):][:500]); continue
    end=time.time()+14
    while time.time()<end:
        time.sleep(1.5); r=ui(False)
        if any(w in r for w in ('This will:','has a tool for this','No steps do this',"can't",'closest','?')) and 'Build it for me' not in r[-60:]: break
    time.sleep(1.5); r=ui(False); shot(f'{k}'); print(f'\n## {k} {q}')
    if 'This will:' in r:
        down(.4); r2=ui(False); extra='' if r2==r else ' || '+r2[-500:]
        print('PLAN',re.sub(r'\{(Change|Remove): [^}]*\} \| (Change|Remove) \| ','',plan(r))[:900]+extra)
        up(.5)
        if tap('Build it',s=6,scroll=True):
            time.sleep(4); b=ui(False); down(.5); time.sleep(1); b2=ui(False); down(.5); b3=ui(False)
            st=[]
            for x in (b,b2,b3):
                for m in re.findall(r'(\d\. [^|]*) \| ',x):
                    if m not in st: st.append(m)
            print('BUILT',st, [m for m in re.findall(r'●[^|]*|\{[^}]*, selected\}|Under [^|]*KB|Under [^|]*MB|Into [^|]*',b+b2+b3)][:14], b[:160].replace('\n',' '))
    else: print('PAGE',r[:900] if 'Build your own' not in r else r[r.find('| Paste | ',300)+9:][:700])
print(crashed())
