n=260
kill(); share(['holiday 05.jpg']); time.sleep(5); shot('mine'); print('MINE FIRST PAGE', [w for w in ui(False).split(' | ') if 'location' in w.lower() or 'My tools' in w]); 
for _ in range(9):
    down(.5); r=ui(False)
    if 'My tools' in r: print('My tools at swipe',_, r[r.find('My tools'):][:300]); shot('mine2'); break
