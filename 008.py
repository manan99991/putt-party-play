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
boot(); print(alive(), len(ids('images/media')), sh('ls /data/local/tmp'), sh(f'pm list packages {PKG}')); shot('back')
sh("wm size 720x1600; wm density 280; settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0")
