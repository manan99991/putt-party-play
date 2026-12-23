import sys, os, subprocess, time
fx = sys.argv[1]
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True).stdout
where = lambda n: "Pictures/Audit" if n.endswith((".jpg", ".png")) else "Movies/Audit" if n.endswith(".mp4") else "Music/Audit" if n.endswith((".mp3", ".m4a", ".wav")) else "Download"
for n in sorted(os.listdir(fx)):
    d = "/sdcard/" + where(n); adb("shell", "mkdir", "-p", d); adb("push", f"{fx}/{n}", f"{d}/{n}"); time.sleep(.15)
print(adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary"))
print(adb("shell", "content", "query", "--uri", "content://media/external/file", "--projection", "_id:_display_name:mime_type"))
