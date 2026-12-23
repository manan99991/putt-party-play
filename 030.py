n=60
sh(f'pm revoke {PKG} android.permission.READ_MEDIA_VIDEO'); time.sleep(2); print(sh(f'dumpsys package {PKG} | grep -E "READ_MEDIA.*granted"'))
go('duplicates','Free up space'); tap('Scan photos',s=5) or tap('Allow',s=5); time.sleep(4); shot('fv'); ui()
if has('allow all') or has('Don’t allow'): print('SYSTEM ASKS'); tap('Don’t allow'); time.sleep(3); shot('fv-no')
time.sleep(40); shot('fv2'); ui()
