from aud import *
def seeread(): open_("seeread"); shot("seeread first"); front(["letter.jpg"]); tap("From Photos", wait=2) or tap("Photos", wait=2) or tap("photo", wait=2); allow(); pick(["letter.jpg"]); time.sleep(6); shot("seeread letter"); up(); shot("seeread letter 2")
def color(): show("colorvision", "color", "Choose a photo", ["coffee.jpg"], ["Tap the photo"], shots=2)
def files():
    for n in ("budget.xlsx","pictures.zip","expenses.csv","lease.pdf"): open_("fileviewer"); tap("Open a file"); pick([n]); time.sleep(4); up(); shot("fileviewer " + n)
def mix(): open_("audiomix"); shot("audiomix first"); tap("Add", wait=3) or tap("Pick"); pick(["meeting.mp3"]); time.sleep(4); shot("audiomix one"); tap("Add", wait=3); pick(["song.mp3"]); time.sleep(4); shot("audiomix two"); up(); shot("audiomix two lower"); tap("Join into one"); until("Share", 60); shot("audiomix joined")
def haves():
    for k, n in (("Video","clip1.mp4"),("Audio","meeting.mp3"),("PDF","lease.pdf"),("File","budget.xlsx")): open_(None); tap(k, True); pick([n]); time.sleep(4); shot("home tile " + k); up(); shot("home tile lower " + k)
def rot(): open_("invoice"); field(); type_("Half typed name"); d.press("back"); back(); open_("invoice", fresh=False); shot("invoice half typed after back"); stop(); open_("invoice"); shot("invoice half typed after restart")
[step(f) for f in (seeread, color, files, mix, haves, rot)]
