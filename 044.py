n=70
T(['IMG_2042.jpg'],'split','Split a bill',14); T(['IMG_2042.jpg'],'keep','Keep it as a receipt',14); T(['blurry.jpg'],'blur','Keep it as a receipt',14); T(['IMG_2043.jpg'],'keepinr','Keep it as a receipt',14)
sh(f'pm grant {PKG} android.permission.READ_MEDIA_IMAGES; pm revoke {PKG} android.permission.READ_MEDIA_VIDEO')
go('duplicates','Free up space'); 
for w in ['Allow','Scan photos']:
    if has(w): tap(w); time.sleep(3)
for w in ['Allow all']:
    if has(w): tap(w); time.sleep(2)
if has('Scan photos'): tap('Scan photos')
time.sleep(40); shot('dup'); ui()
go('autorun','Smart autorun')
