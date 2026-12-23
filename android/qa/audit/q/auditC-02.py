from aud import *
# Built tools, run on several real files, and where the results land.
def receipts_pdf():
    open_("builder"); front(["receipt1.jpg","receipt2.jpg","receipt3.jpg"]); field(); type_("put my receipts into one PDF"); d.press("back"); tap("Build it for me"); time.sleep(2); shot("receipts pdf built"); up(4); shot("receipts pdf foot"); tap("Save", True); time.sleep(2); shot("saved to"); tap("My tools") ; shot("my tools"); tap("Run", True); shot("run page"); tap("Choose"); allow(); pick(["receipt1.jpg","receipt2.jpg","receipt3.jpg"]); time.sleep(12); shot("run result"); up(); shot("run result 2"); back(); shot("back from run")
def template_receipt():
    open_("builder"); tap("Templates"); shot("templates"); tap("Photo", True); shot("templates photo"); tap("Run", True); shot("template run"); back(); shot("back from template run")
def have():
    for k, n in (("Photo","receipt1.jpg"),("Video","clip1.mp4"),("Audio","meeting.mp3"),("PDF","lease.pdf")):
        open_("builder"); tap(k, True); allow(); pick([n]); time.sleep(3); shot("builder have " + k)
def many_share():
    # As a person does: Files, choose four pictures, Share, Tenzy.
    open_(None); sh("am start -a android.intent.action.VIEW -d content://com.android.externalstorage.documents/document/primary%3APictures%2FAudit -t vnd.android.document/directory"); time.sleep(4); shot("files app"); h = find("receipt1.jpg")
    if h: d.long_click(*h[0].mid, 1)
    for n in ("receipt2.jpg","receipt3.jpg","receipt4.jpg"): tap(n)
    shot("four chosen"); tap("Share"); time.sleep(3); shot("share sheet"); tap("Tenzy"); time.sleep(4); shot("four shared to Tenzy"); up(); shot("four shared lower")
def business():
    open_(None); tap("Settings"); tap("I run a small business"); shot("business on"); back(); shot("home business"); tap("All helpers"); up(2); shot("helpers with business"); tap("Business"); shot("business shelf")
[step(f) for f in (receipts_pdf, template_receipt, have, many_share, business)]
