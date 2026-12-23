from aud import *
def conv():
    open_("audioconvert"); tap("Pick files", wait=3) or tap("Pick", wait=3); pick(["meeting.mp3", "noisy.wav"]); time.sleep(4); shot("convert in"); tap("Convert all to M4A"); time.sleep(20); shot("convert done"); up(1); shot("convert done lower"); tap("Save", wait=4); time.sleep(2); shot("convert saved"); d.press("back"); time.sleep(1); shot("convert after back")
def photo():
    front(["menu.jpg"]); open_("translate"); tap("English", True); time.sleep(1); shot("language list"); tap("Italian", True); tap("Camera", True); tap("Spanish", True); tap("English", True); shot("from italian"); tap("Library"); allow(); pick(["menu.jpg"]); time.sleep(25); shot("photo translated"); up(1); shot("photo translated lower")
def park():
    open_(None); tap("Save spot"); time.sleep(2); tap("Save this spot"); time.sleep(6); allow(); shot("spot saved"); open_(None); shot("home with spot"); open_("gpsdash"); time.sleep(2); shot("gps with spot")
def merge(): open_("contacts"); time.sleep(3); tap("Merge 2 into one"); time.sleep(3); allow(); shot("merged"); tap("Merge", True, wait=3); time.sleep(3); shot("merged 2")
def unsaved(): open_("voice"); tap("Record", True); time.sleep(8); d.press("back"); time.sleep(2); shot("back while recording"); open_("voice"); shot("recording after back")
[step(f) for f in (conv, photo, park, merge, unsaved)]
