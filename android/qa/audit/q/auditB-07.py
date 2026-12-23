from aud import *
# Join two at once, compress for real, convert two, name a real MP3.
def two(route, go, label):
    open_(route); tap("Pick files"); time.sleep(2); tap("Audio", True, wait=2); time.sleep(2); shot(label + " files list"); 
    h = [n for n in nodes() if n.t.endswith((".mp3",".m4a",".wav"))]; log([n.t for n in h])
    if len(h) > 1:
        d.long_click(*h[0].mid, 1); time.sleep(1); d.click(*h[1].mid); time.sleep(1); tap("Select", True, wait=2) or tap("Open", True, wait=2)
    time.sleep(5); shot(label + " two in"); up(); shot(label + " two in lower"); tap(go); time.sleep(12); shot(label + " done"); up(); shot(label + " done lower"); tap("Save", True); time.sleep(2); shot(label + " saved"); tap("Share", True); sharesheet(label)
def mix(): two("audiomix", "Join into one", "mix")
def conv(): two("audioconvert", "Convert", "convert")
def comp(): open_("audiocompress"); tap("Pick a file"); pick(["meeting.mp3"]); time.sleep(4); tap("Fit under a size"); time.sleep(1); shot("compress sizes"); tap("Pick quality"); tap("Smallest"); tap("Compress", True, nth=len(find("Compress", True)) - 1); time.sleep(10); shot("compress done"); 
def tags(): open_("audiotags"); tap("Pick a file"); pick(["song.mp3"]); time.sleep(10); shot("tags mp3"); tap("Use this name"); time.sleep(5); shot("tags done")
[step(f) for f in (mix, conv, comp, tags)]
