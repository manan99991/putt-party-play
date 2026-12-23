n=190
print(sh('md5sum /sdcard/DCIM/Camera/holiday\\ 1[67].jpg /sdcard/DCIM/Camera/holiday\\ 2[34].jpg; ls -la /sdcard/DCIM/Camera | tail -60 | cut -c30-'))
print(sh('content query --uri content://media/external/video/media --projection _display_name:duration:_size')); print(sh('content query --uri content://media/external/images/media --projection _display_name:_size:date_added:datetaken:width | grep -E "holiday (16|17|23|24)"'))
print(sh(f'dumpsys package {PKG} | grep -E "READ_MEDIA.*granted"'))
go('duplicates','Free up space'); time.sleep(3); shot('du'); ui(); tap('Rescan',s=5) or tap('Scan photos',s=5); time.sleep(60); ui(); shot('du2')
