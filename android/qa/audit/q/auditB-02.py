from aud import *
# Sound tools with a spoken recording.
def A(route, label, files=("meeting.mp3",), go=None, wait=("Share","Couldn't"), t=90):
    open_(route); shot(label + " first"); h = [n for n in nodes() if n.click and re.search("(?i)pick|choose|file|audio", n.w)]; log("  buttons", [n.w for n in h]); (tap("Pick a file", wait=2, scroll=False) or tap("Pick", wait=2, scroll=False) or tap("Choose", wait=2)); allow(); pick(list(files)); time.sleep(6); shot(label + " picked"); up(); shot(label + " picked lower")
    if go: tap(go); time.sleep(2); shot(label + " working"); until(list(wait), t); shot(label + " result"); up(); shot(label + " result lower")
def edit(): A("audioedit", "audioedit", go="Make the clip")
def ring(): A("ringtone", "ringtone", ("song.mp3",), "Make")
def mix(): A("audiomix", "audiomix", ("meeting.mp3","song.mp3"), "Join")
def clean(): A("audioclean", "audioclean", ("noisy.wav",), "Clean it up")
def comp(): A("audiocompress", "audiocompress", go="Make")
def conv(): A("audioconvert", "audioconvert", go="Convert")
def tags(): A("audiotags", "audiotags", ("voicenote.m4a",), "Use this name")
def sound(): A("soundboard", "soundboard", ("voicenote.m4a",), "Chipmunk", ("Share",))
def meet(): A("meetingnotes", "meetingnotes", t=150); time.sleep(40); shot("meetingnotes later"); up(); shot("meetingnotes later 2"); up(); shot("meetingnotes later 3")
def hubs(): open_("audiostudio"); shot("audiostudio"); open_("speechnotes"); shot("speechnotes"); open_("audiolab"); shot("audiolab"); allow(); shot("audiolab 2"); up(); shot("audiolab 3")
[step(f) for f in (edit, ring, mix, clean, comp, conv, tags, sound, meet, hubs)]
