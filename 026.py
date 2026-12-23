n=20
T(['qr on the wall.jpg'],'qr0','Open',4)
kill(); share(['qr on the wall.jpg']); time.sleep(5); r=ui(False)
for _ in range(10):
    if 'QR' in ui(False): break
    down(.5)
print('QR IN LIST', [w for w in ui(False).split(' | ') if 'QR' in w or 'code' in w]); shot('qrl')
f=[x for x in find('Read a QR')+find('QR code is safe')+find('Scan a QR')]
if f: b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(10); shot('qr1'); ui()
sh(f'pm revoke {PKG} android.permission.POST_NOTIFICATIONS'); go('medicine','Medicine reminders'); tap('Add a medicine'); time.sleep(2); shot('med'); ui()
kill(); share(['IMG_2041.jpg']); wait(['to my expense'],50); shot('one'); ui(); tap('Add 1 to my'); time.sleep(3); shot('one2'); ui()
