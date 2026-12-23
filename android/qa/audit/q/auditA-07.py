from aud import *
def sheet():
    open_("autoruns"); tap("New receipts"); time.sleep(1); tap("Test run"); time.sleep(20); allow(); time.sleep(10); shot("receipts waiting"); tap("HOT DOG", wait=3); time.sleep(1); shot("receipt opened"); back() if not has("Receipts waiting") else None
    tap("Add 6") or tap("Add "); time.sleep(3); shot("added to sheet"); open_(None); tap("My stuff"); h = [n for n in nodes() if n.click and "sheet" in n.w.lower()]; log([n.w for n in h]); tap("sheet", True, wait=2) or tap("sheets", True); time.sleep(2); shot("my sheets"); tap("Expenses", wait=3); time.sleep(2); shot("sheet open"); up(); shot("sheet open lower"); tap("Send", wait=2) or tap("Share", wait=2); time.sleep(3); shot("sheet send"); sharesheet("sheet")
def counts():
    for w in ("results kept","sheets","helpers","autoruns on"): open_(None); tap("My stuff"); (tap(w, True, wait=2, scroll=False) or tap(w.rstrip("s"), True, wait=2, scroll=False)); time.sleep(1.5); shot("count " + w); back(); shot("back from " + w)
def calendar(): sh("input keyevent HOME"); time.sleep(1); log(sh("cmd package query-activities --brief -a android.intent.action.VIEW -d content://com.android.calendar/time/1798000000000")); log(sh("cmd package query-activities --brief -a android.intent.action.VIEW -d content://com.android.contacts/contacts/1")); sh("am start -a android.intent.action.VIEW -d content://com.android.calendar/time/1798000000000"); time.sleep(3); shot("a calendar day tapped"); 
def link(): 
    for i in (1, 2): open_(None); sh(f"am start -a android.intent.action.VIEW -d 'https://example.com' "); 
def rotate(): open_("collage"); sh("cmd window user-rotation lock 1"); time.sleep(2); shot("sideways"); sh("cmd window user-rotation lock 0")
def kill():
    # Android closes the app in the background; the person comes back from Recents.
    front(["receipt1.jpg","receipt2.jpg"]); open_(None); tap("Photo", True); pick(["receipt1.jpg","receipt2.jpg"]); time.sleep(3); shot("two photos"); sh("input keyevent HOME"); time.sleep(1); sh(f"am kill {PKG}"); time.sleep(1); sh(f"am start -n {ACT} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"); time.sleep(4); shot("two photos after Android closed it")
def reminders(): open_(None); field(); type_("remind me to call Mum tomorrow at 9am"); d.press("back"); time.sleep(1); shot("home ask reminder"); tap("Set this reminder"); allow(); time.sleep(1); shot("home reminder set")
def feedback(): open_(None); tap("Settings"); tap("Rate Tenzy"); time.sleep(3); shot("rate"); open_(None); tap("Settings"); tap("Permissions"); time.sleep(2); shot("permissions"); open_("privacy"); shot("privacy"); open_(None); tap("Settings"); up(3); tap("Restore purchases"); time.sleep(3); shot("restore", True); tap("Terms of Service"); time.sleep(5); shot("terms of service"); open_(None); tap("Settings"); tap("Share Tenzy with a friend"); sharesheet("friend")
[step(f) for f in (sheet, counts, calendar, rotate, kill, reminders, feedback)]
