n=500
def far(name,k=16):
    for _ in range(k):
        f=[x for x in find(name) if 60<x['b'][1] and x['b'][3]<1540]
        if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.5); return True
        d.swipe(360,1200,360,700,.25); time.sleep(.6)
    print('NOT FOUND',name); return False
def pin():
    time.sleep(3); r=ui(False)
    if 'PIN' in r or 'screen lock' in r.lower() or 'EditText' in str([x['c'] for x in nodes()]): sh('input text 1234; input keyevent 66'); time.sleep(4)
print(sh('ls -la "/sdcard/DCIM/Camera/" | grep -E "holiday 0[12]|heavy"'))
kill(); share(['holiday 01.jpg']); time.sleep(6); far('Lock it away') or far('Hide private photos'); time.sleep(4); shot('v1'); print('V1',ui(False)[:600]); tap('Unlock',s=4); shot('v2'); print('V2',ui(False)[:500]); pin(); shot('v3'); print('V3',ui(False)[:900])
if has('Take it out of the gallery'): tap('Take it out of the gallery'); time.sleep(4); print('ASK',ui(False)[:300]); shot('v4'); tap('Allow',s=5); time.sleep(4); print('V4',ui(False)[:700])
print(sh('ls -la "/sdcard/DCIM/Camera/" | grep -E "holiday 01"'))
app(); go('vault','Hide private photos'); tap('Unlock',s=4); pin(); shot('v5'); print('V5',ui(False)[:900])
