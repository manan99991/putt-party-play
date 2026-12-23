from aud import *
# Settings links, autoruns that run, a receipt kept, Try it on one's own, deleting and putting back.
def links():
    for w in ("Permissions","Send feedback","Share Tenzy with a friend","Privacy","About"):
        open_(None); tap("Settings"); ok = tap(w, True); time.sleep(3); shot("settings " + w); log("  front app:", d.app_current().get("package"))
def rate(): sh("logcat -c -b crash"); open_(None); tap("Settings"); tap("Rate Tenzy"); time.sleep(3); shot("rate"); log("CRASH LOG", sh("logcat -d -b crash | grep -E 'FATAL|Exception|SettingsScreen' | head -8"))
def runs():
    for w in ("New paper into searchable PDFs","My newest photos as one collage","Business cards into my contacts","My week, as one short film","Nudge me about overdue invoices","Back up my contacts every week"):
        open_("autoruns"); tap(w); time.sleep(1); shot("autorun " + w); tap("Test run"); time.sleep(2); allow(); time.sleep(30); shot("autorun result " + w)
def bin_():
    open_("builder"); tap("My tools"); tap("More"); shot("tool menu"); tap("Delete", True); time.sleep(1); shot("tool deleted"); open_("recentlydeleted"); shot("bin"); tap("Put back", wait=2); time.sleep(1); shot("put back")
def paywallfree(): open_(None, pro=False); tap("All helpers"); tap("Photos", True); shot("locks in lists"); open_("builder", pro=False); field(); type_("turn my photo into a pencil sketch"); d.press("back"); tap("Build it for me"); up(4); tap("Save", True); time.sleep(2); shot("free build saved")

sh('am force-stop com.android.intentresolver; am force-stop com.google.android.gm; input keyevent HOME'); open_(None); tap('Dismiss', wait=4)
def last():
    sh("pm grant com.tenzy.toolkit android.permission.POST_NOTIFICATIONS")
    for j in ("remind me to take out the trash every Tuesday at 7pm","black out names in a pdf","order me a pizza"):
        open_("builder"); field(); type_(j); d.press("back"); tap("Build it for me"); time.sleep(3); shot("built " + j); up(2); shot("built lower " + j)

def conv(fmt):
    open_("audioconvert"); tap("Pick files"); pick(["song.mp3"]); time.sleep(4); tap(fmt); time.sleep(1); h = find("Convert", True); log("buttons", [x.mid for x in h])
    if h: d.click(*max(h, key=lambda x: x.mid[1]).mid)
    until(["Save"], 60); shot("converted " + fmt); tap("Save", True, wait=3); time.sleep(2); shot("saved " + fmt)
[step(lambda f=f: conv(f)) for f in ("M4A (AAC)", "WAV", "OGG")]
log(sh("ls -l /sdcard/Music/Tenzy"))

[step(f) for f in (last, runs, bin_, paywallfree)]
