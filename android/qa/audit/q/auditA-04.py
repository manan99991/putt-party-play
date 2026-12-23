from aud import *
def vault(): open_("vault"); shot("vault first"); tap("Unlock", wait=2); time.sleep(2); shot("vault unlock"); up(); shot("vault 2")
def invoice():
    open_("invoice"); shot("invoice first"); up(); shot("invoice 2"); up(); shot("invoice 3"); down(4)
    f = [n for n in nodes() if n.c == "EditText"]; log("boxes", len(f))
    for i, v in enumerate(["Shah Repairs, 630 555 0100", "Priya Raman", "Fix kitchen tap", "2", "85.50"]):
        ns = [n for n in nodes() if n.c == "EditText"]
        if i < len(ns): d.click(*ns[i].mid); time.sleep(.6); type_(v)
    d.press("back"); shot("invoice filled"); tap("Make PDF"); time.sleep(5); shot("invoice made"); up(); shot("invoice made 2"); tap("Send", True); time.sleep(3); shot("invoice share sheet"); back()
def mileage():
    open_("mileage"); shot("mileage first"); up(); shot("mileage 2"); down(2)
    for lab, v in (("From","Office"),("To","Client"),("Why","Site visit"),("Miles","42.5")):
        tap(lab, wait=2); type_(v)
    d.press("back"); tap("Add drive"); shot("mileage added"); tap("Send to accountant"); time.sleep(2); shot("mileage export"); tap("Send spreadsheet"); time.sleep(3); shot("mileage share sheet"); back()
def pricelist():
    open_("pricelist"); shot("pricelist first"); tap("What"); type_("Faucet repair"); tap("Price", True, wait=2); type_("95"); d.press("back"); tap("Add to list"); shot("pricelist added"); tap("Make PDF"); time.sleep(4); shot("pricelist pdf"); up(); shot("pricelist pdf 2")
def recent(): open_(None); tap("My stuff"); tap("Recently deleted"); shot("recently deleted"); back(); shot("back from deleted"); tap("result"); shot("results kept"); back(); tap("sheets"); shot("my sheets")
def autoruns(): open_("autoruns"); shot("autoruns"); up(); shot("autoruns 2"); up(); shot("autoruns 3"); down(4); s = [n for n in nodes() if n.click and n.c in ("Switch","CheckBox")]; log(len(s)); s and d.click(*s[0].mid); time.sleep(2); allow(); shot("autoruns one on")
def reminder(): open_(None); tap("My stuff"); field(); type_("remind me to call Mum every Sunday at 6pm"); d.press("back"); tap("Set reminder"); time.sleep(1); allow(); shot("reminder set"); up(); tap("Test run"); time.sleep(2); sh("cmd statusbar expand-notifications"); time.sleep(1.5); shot("reminder notification"); tap("Mum"); time.sleep(3); shot("reminder tapped")
def search(): 
    for q in ("remove background","scan receipt","convert video to mp3","medicine","timer","fix blurry photo","sign pdf"): open_(None, fresh=False) if False else None; open_(None); field(); type_(q); d.press("back"); shot("search " + q)
[step(f) for f in (vault, invoice, mileage, pricelist, recent, autoruns, reminder, search)]
