n=130
app(); tap('My stuff'); tap('Set an autorun'); time.sleep(3)
for k,nm in enumerate(['New receipts into my expense sheet','Back up my contacts every week','Tidy up screenshots, duplicates and bursts','Business cards into my contacts']):
    tap(nm,s=25); time.sleep(3); shot('auto%d'%k); print('\n##',nm); ui(); down(); ui(); shot('auto%db'%k)
    back(); time.sleep(1.5)
    if not has('Smart autoruns'): app(); tap('My stuff'); tap('Set an autorun'); time.sleep(3)
