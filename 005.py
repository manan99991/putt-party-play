print(sp.getoutput('adb devices; ps aux | grep -c "[q]emu"; tail -25 ~/work/putt-party-play/putt-party-play/emulator.log; free -m; df -h / | tail -1; sudo dmesg | tail -5'))
