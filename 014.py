n=500
app(); tap('All helpers'); 
for g in ['Camera','Photos','Video','Documents','Audio','Words','Everyday','Phone']:
    tap(g+', ',s=8); time.sleep(1.5); shot(g); print('\n##',g); ui()
    for _ in range(4):
        down(.5)
    print('...'); ui(); shot(g+'2')
    for _ in range(5): up(.6)
    back(); time.sleep(1)
    if not has('92 helpers'): app(); tap('All helpers')
