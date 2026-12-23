print(sp.getoutput('timeout 20 adb shell "ps -A -o PID,NAME,PCPU --sort=-%cpu | head -22"'))
