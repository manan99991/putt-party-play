from aud import *
for x in ('READ_MEDIA_IMAGES','READ_MEDIA_VIDEO'): sh(f'pm grant {PKG} android.permission.{x}')
sh("input keyevent HOME"); seen_welcome()
FILES = sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER com.google.android.documentsui").splitlines()[-1]
def fromfiles(names, folder="Download", to="Tenzy"):
    open_(None); sh(f"am start -a android.intent.action.VIEW -d content://com.android.externalstorage.documents/document/primary%3A{folder.replace('/', '%2F')} -t vnd.android.document/directory -n {FILES}"); time.sleep(3.5)
    h = [x for x in find(names[0]) if "Preview" not in x.d]
    if not h: up(); h = [x for x in find(names[0]) if "Preview" not in x.d]
    if not h: log("?? not listed", names, words()[:30]); shot("files missing"); return False
    d.long_click(*h[0].mid, 1); time.sleep(1)
    for n in names[1:]:
        g = [x for x in find(n) if "Preview" not in x.d]; g and d.click(*g[0].mid); time.sleep(.6)
    tap("Share"); time.sleep(3); ok = tap(to, wait=4); time.sleep(4); return ok
def types():
    for n in ("budget.xlsx","expenses.csv","notes.txt","pictures.zip","form.pdf"):
        if fromfiles([n]): shot("from Files " + n); up(); shot("from Files lower " + n); down(2); tap("Open", True); time.sleep(3); up(); shot("opened " + n)
def many():
    if fromfiles(["receipt1.jpg","receipt2.jpg","receipt3.jpg","receipt4.jpg"], "Pictures/Audit"): shot("four receipts shared"); tap("Open", True); time.sleep(3); shot("four receipts opened"); back(); shot("back to four"); tap("receipt2"); time.sleep(3); shot("one of the four"); back(); shot("back to four again")
    if fromfiles(["form.pdf","lease.pdf","scanned.pdf"]): shot("three pdfs shared")
def run_(label, scroll=0):
    h = find(label); 
    for _ in range(8):
        if h: break
        up(); h = find(label)
    if not h: log("?? no flow", label); return
    r = [n for n in find("Run", True) if abs(n.mid[1] - h[0].mid[1]) < 60]; d.click(*r[0].mid)
def flows():
    share("receipt1.jpg", "image/jpeg"); run_("Read a receipt into your expenses"); time.sleep(8); shot("receipt into expenses"); up(); shot("receipt into expenses 2")
    share("receipt1.jpg", "image/jpeg"); run_("Photos into one collage"); time.sleep(6); shot("one photo collage"); up(); shot("one photo collage 2")
    share("receipt1.jpg", "image/jpeg"); run_("Scan a document to a PDF"); time.sleep(8); shot("receipt to pdf"); up(); shot("receipt to pdf 2"); tap("Save or share"); sharesheet("receipt pdf")
    share("businesscard.jpg", "image/jpeg"); run_("Turn a business card"); time.sleep(8); shot("card to contact"); up(); shot("card to contact 2")
    fromfiles(["lease.pdf"]); run_("Sum up a PDF"); time.sleep(8); shot("pdf summed"); up(); shot("pdf summed 2")
    share("clip1.mp4", "video/mp4"); run_("Grab a still"); time.sleep(8); shot("still"); up(); shot("still 2")
    share("clip2.mp4", "video/mp4"); run_("Shrink a video for chat"); time.sleep(2); shot("shrink working"); time.sleep(40); shot("shrink done"); up(); shot("shrink done 2")
def templates():
    open_("builder"); tap("Templates"); shot("templates"); front(["receipt1.jpg","receipt2.jpg","receipt3.jpg"]); run_("Receipt into this month"); time.sleep(1); shot("expense run page"); tap("Choose photos"); pick(["receipt1.jpg","receipt2.jpg","receipt3.jpg"]); time.sleep(12); shot("three receipts run"); up(); shot("three receipts run 2"); open_(None); tap("My stuff"); shot("counts now"); d.click(958, 610); time.sleep(2); shot("my sheets"); up(); shot("my sheets 2"); tap("Send", True, wait=3); time.sleep(3); sharesheet("my sheet"); open_(None); tap("My stuff"); d.click(740, 610); time.sleep(2); shot("results kept")
def business(): open_(None); tap("Settings"); tap("I run a small business"); shot("business on"); tap("Home", True); shot("home business"); tap("All helpers"); up(3); shot("helpers with business"); tap("Business"); shot("business shelf")
[step(f) for f in (business, flows, many, templates, types)]
