n=190
far('Keep 2 smaller copies',4); time.sleep(6); print('SYSTEM',ui(False)[:300]); tap('Allow',s=4); time.sleep(6); shot('kept'); print('AFTER',ui(False)[:500]); getall('part')
print(sh('content query --uri content://media/external/images/media --projection _display_name:_size:owner_package_name | grep -E "place|plain|IMG_2041"'))
print(sh('getprop ro.build.version.release; dumpsys package com.google.android.providers.media.module | grep versionName; cmd appops get '+PKG+' ACCESS_MEDIA_LOCATION'))
