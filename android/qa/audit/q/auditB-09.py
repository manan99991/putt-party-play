from aud import *
def park():
    open_(None); sh("cmd location providers send-extra-command gps x"); tap("Save spot"); time.sleep(12); shot("before saving"); tap("Save this spot"); time.sleep(4); shot("spot saved"); open_(None); shot("home with spot")
def conv():
    open_("audioconvert"); tap("Pick files"); pick(["song.mp3"]); time.sleep(4); shot("convert in"); tap("Convert to M4A", wait=3) or tap("Convert all to M4A", wait=3); time.sleep(15); shot("convert done"); tap("Save", True, wait=4); time.sleep(2); shot("convert saved")
def biz():
    open_(None); tap("Settings"); time.sleep(1); shot("settings"); tap("I run a small business"); time.sleep(1); shot("business switch"); open_(None); time.sleep(1); shot("home business"); tap("All helpers"); time.sleep(1); shot("helpers business"); up(3); shot("helpers business end")
[step(f) for f in (park, conv, biz)]
