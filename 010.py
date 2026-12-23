import time as _t
def boot(mem=3500,gpu="swangle"):
    global d
    pass
    E=os.environ['ANDROID_HOME']+'/emulator/emulator'; sp.run('pkill -9 qemu; sleep 2; rm -f ~/.android/avd/dev.avd/*.lock ~/.config/.android/avd/dev.avd/*.lock',shell=True)
    sp.Popen(f'nohup {E} -avd dev -no-window -no-audio -camera-back emulated -no-boot-anim -gpu {gpu} -no-snapshot -memory {mem} > /tmp/emu.log 2>&1 &',shell=True)
    sp.run(['timeout','300','adb','wait-for-device'])
    for i in range(60):
        if sh('getprop sys.boot_completed').strip()=='1': break
        _t.sleep(4)
    _t.sleep(15); d=u2.connect(); d.implicitly_wait(3); sh('settings put secure show_ime_with_hard_keyboard 0')
def alive():
    return 'device' in sp.getoutput('adb devices').split('\n')[1:2].__str__()
boot(); print(len(ids('images/media')), sh('ls /data/local/tmp'), sh(f'pm list packages {PKG}')); shot('back')
sh("rm -f /data/local/tmp/sh.dex"); print(adb("push","/tmp/sh/classes.dex","/data/local/tmp/sh.dex")); sh("sync; chmod 644 /data/local/tmp/sh.dex")
share(['IMG_2041.jpg','IMG_2042.jpg','IMG_2043.jpg','IMG_2044.jpg']); time.sleep(5); shot('four'); ui()
wait('186.38|excel|sheet',60); time.sleep(12); shot('read'); ui(); down(.5); shot('read2'); ui(); print(alive())
