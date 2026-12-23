from aud import *
# Files handed over by the Files app itself (the real way), so Tenzy really may read them.
def fromfiles(names, folder="Download"):
    open_(None); sh(f"am start -a android.intent.action.VIEW -d content://com.android.externalstorage.documents/document/primary%3A{folder.replace('/', '%2F')} -t vnd.android.document/directory"); time.sleep(3)
    h = find(names[0]); 
    if not h: up(); h = find(names[0])
    if not h: log("?? not listed", names); shot("files missing"); return False
    d.long_click(*h[0].mid, 1); time.sleep(1)
    for n in names[1:]: tap(n)
    tap("Share"); time.sleep(2.5); shot("share sheet " + names[0], True); ok = tap("Tenzy"); time.sleep(4); return ok
def types():
    for n in ("budget.xlsx","expenses.csv","notes.txt","pictures.zip","form.pdf"):
        if fromfiles([n]): shot("from Files " + n); tap("Open", True); time.sleep(3); shot("opened " + n); up(); shot("opened lower " + n)
def pdfs():
    if fromfiles(["form.pdf","lease.pdf","scanned.pdf"]): shot("three pdfs shared"); up(); shot("three pdfs lower")
def mixed():
    if fromfiles(["receipt1.jpg","receipt2.jpg","receipt3.jpg","receipt4.jpg"], "Pictures/Audit"): shot("four receipts shared"); tap("Open", True); time.sleep(3); shot("four receipts opened"); back(); tap("receipt"); time.sleep(3); shot("one of the four"); back(); shot("back to four")
def runone():
    share("receipt1.jpg", "image/jpeg"); tap("Run", True); time.sleep(8); shot("receipt into expenses"); up(); shot("receipt into expenses 2"); up(); shot("receipt into expenses 3"); back(); shot("back after run")
def largest():
    sh("settings put system font_scale 2.0"); time.sleep(2)
    for r in (None,"collage","invoice","findphone","builder","paywall","translate","contacts","vault","autoruns"): open_(r); shot("big text " + str(r)); up(); shot("big text lower " + str(r), True)
    open_(None); tap("My stuff"); shot("big text my stuff"); tap("Settings"); shot("big text settings"); share("receipt1.jpg","image/jpeg"); shot("big text share"); sh("settings put system font_scale 1.0")
[step(f) for f in (types, pdfs, mixed, runone, largest)]
