if len(ids('images/media'))<30:
    put(*sorted(f for f in os.listdir(IN+'/files') if f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))),to='DCIM/Camera')
    put(*sorted(f for f in os.listdir(IN+'/files') if not f.endswith(('.jpg','.png','.HEIC','.mp4','.mov'))))
app(); time.sleep(6); shot('first')
for w in ['Skip','Start','Continue','Get started']:
    if has(w): tap(w,s=4)
time.sleep(2); ui()
SET=8
Q=["shrink this photo so it's under 300 KB", 'my video is sideways, fix it and take the sound out', 'give me the words from this photo in french', 'turn these receipts into a spreadsheet', 'black out my address on this photo and send it on whatsapp', 'keep only pages 2 and 3 of this pdf and lock it', 'make my voice memo into bullet points', 'make this photo look like a pencil sketch', 'put my shop name across this photo and shrink it', 'turn this pdf into plain text and translate it to german', 'make a sticker out of my cat photo', 'cut my video down to the first 20 seconds and make it a gif', 'slow this video to half speed', 'take where and when out of my photo and turn it into a pdf', 'save the sound of this video and write down what they say', 'does this text from my bank look fake', 'put my phone number into a qr code', 'sum up this web page and email it to me', 'make this invoice pdf small enough to email', 'read this document to me', 'write the date on my photo', "make it brighter and black and white (it's a photo)", 'make a passport photo and put it under 240 KB', 'find the cheapest per ounce on this shelf photo', 'turn my meeting recording into a to do list and send it by message', 'teach my dog to sit', 'book me a table for two', 'remove the person behind me in this photo', 'hazme un resumen de este audio', 'traduce este pdf al francés', 'convierte esta foto a png y quítale la ubicación', 'Drehe das Video und mach es kleiner', 'Lies den Text aus diesem Foto vor', 'Mach aus dem Rezept-Foto eine Einkaufsliste', 'mets cette vidéo en vitesse deux fois plus rapide', 'transforme ce texte en pdf et protège-le avec un mot de passe', 'crea un codice qr da questo link', 'corta o vídeo nos primeiros 15 segundos e tira o som', 'PDFを要約して', 'इस फोटो से टेक्स्ट निकालो']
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
