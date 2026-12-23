from aud import *
def conv(fmt):
    open_("audioconvert"); tap("Pick files"); pick(["song.mp3"]); time.sleep(4); tap(fmt); time.sleep(1); h = find("Convert", True); log("buttons", [x.mid for x in h])
    if h: d.click(*max(h, key=lambda x: x.mid[1]).mid)
    until(["Save"], 60); shot("converted " + fmt); tap("Save", True, wait=3); time.sleep(2); shot("saved " + fmt)
[step(lambda f=f: conv(f)) for f in ("M4A (AAC)", "WAV", "OGG")]
log(sh("ls -l /sdcard/Music/Tenzy"))
