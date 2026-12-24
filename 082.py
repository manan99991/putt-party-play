n=60
b=[x for x in find('Shrink 9') if x['b'][3]<1600]; b=b[-1]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(3); t=time.time()
while time.time()-t<300:
    r=ui(False)
    if 'Look at' in r or 'smaller copies' in r or 'Left as' in r or 'Keep' in r and '%' not in r: break
    time.sleep(4)
shot('res'); print(int(time.time()-t),ui(False)[:2500]); down(); shot('res2'); print('\nDOWN',ui(False)[:2500]); st()
