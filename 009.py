print(sp.getoutput('tail -30 /tmp/emu.log; ps aux | grep -c "[q]emu"; ls -laR /tmp/android-runner/emu-crash-37.3.10.db | tail -30; $ANDROID_HOME/emulator/emulator -help-gpu | tail -40'))
