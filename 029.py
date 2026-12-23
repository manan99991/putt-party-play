n=40
sh(f'pm grant {PKG} android.permission.READ_MEDIA_IMAGES')
go('duplicates','Free up space'); shot('fs0')
for w in ['Allow','Scan photos']:
    if has(w): tap(w); time.sleep(3); shot('fs-'+w[:5]); ui(); break
if has('Allow all'): 
    print('SYSTEM ASKS'); tap('Don’t allow'); time.sleep(2); shot('fs-no'); ui()
if has('Scan photos'): tap('Scan photos')
time.sleep(45); shot('fs2'); ui(); down(); ui()
sh(f'pm grant {PKG} android.permission.READ_MEDIA_VIDEO'); go('duplicates','Free up space'); tap('Scan photos',s=5) or tap('Rescan',s=5); time.sleep(50); shot('fs3'); ui(); print(crashed())
