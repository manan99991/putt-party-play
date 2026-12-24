n=150
sh('rm "/sdcard/DCIM/Camera/place (1).jpg" "/sdcard/DCIM/Camera/plain (1).jpg"'); put('place.jpg','plain.jpg',to='DCIM/Camera')
for p in ('com.google.android.providers.media.module','com.android.providers.media.module','com.android.providers.media'): sh(f'am force-stop {p}')
kill(); time.sleep(6); st()
r=V('photos','Find big photos','poff2',400)
m=re.search(r'(Keep \d+ smaller cop\w+|Keep the smaller copy)',r); print(m and m[1])
if m: far(m[1]); time.sleep(6); print('SYSTEM',ui(False)[:300]); tap('Allow',s=4); time.sleep(6); getall('off2')
st()
# the same photo opened by the page that makes a copy safe to post
kill(); share(['motion.jpg']); time.sleep(4); print(ui(False)[:200])
