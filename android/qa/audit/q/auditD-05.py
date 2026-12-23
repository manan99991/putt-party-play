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
sh('am force-stop com.android.intentresolver; am force-stop com.google.android.gm; input keyevent HOME')
[step(f) for f in (runs, bin_, paywallfree)]
