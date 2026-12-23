from aud import *
def fill(pairs):
    for lab, v in pairs: 
        h = [n for n in nodes() if n.pkg == PKG and lab.lower() in (n.t + n.d).lower()]
        if not h: up(); h = [n for n in nodes() if n.pkg == PKG and lab.lower() in (n.t + n.d).lower()]
        if h: d.click(*h[0].mid); time.sleep(.7); type_(v); d.press("back") if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown") else None; time.sleep(.5)
        else: log("?? no box", lab)
def invoice():
    open_("invoice"); fill([("From —","Shah Repairs"),("Bill to","Priya Raman"),("Work done","Fix kitchen tap"),("Price each","1,200.50"),("Tax %","8")]); shot("invoice filled"); tap("Make PDF"); time.sleep(5); shot("invoice made"); up(); shot("invoice made 2"); tap("Send", True); sharesheet("invoice"); open_("invoice"); shot("invoice after restart"); tap("Paid", True); shot("invoice paid")
def mileage():
    open_("mileage"); up(); fill([("From","Office"),("To","Client site"),("Why —","Site visit"),("Miles","42.5")]); 
    e = [n for n in nodes() if n.c == "EditText"]; log("miles boxes", [n.t for n in e]); e and (d.click(*e[-1].mid), time.sleep(.6), type_("42.5"), d.press("back")); tap("Add drive", True); shot("mileage added"); down(2); tap("Send to accountant"); time.sleep(2); shot("mileage export"); tap("Send spreadsheet"); sharesheet("mileage"); open_("mileage"); shot("mileage after restart")
def pricelist():
    open_("pricelist"); fill([("What —","Faucet repair")]); e = [n for n in nodes() if n.c == "EditText"]; d.click(*e[2].mid); time.sleep(.6); type_("95"); d.press("back"); tap("Add to list"); shot("pricelist added"); tap("Make PDF"); time.sleep(4); shot("pricelist pdf"); tap("Send", True); sharesheet("pricelist")
def vault():
    log(sh("locksettings set-pin 1234")); open_("vault"); tap("Unlock"); time.sleep(2); shot("vault asks", True); sh("input text 1234"); sh("input keyevent 66"); time.sleep(3); shot("vault open"); up(); shot("vault open 2"); down(2); tap("Note", True); time.sleep(1); shot("vault new note"); fill([("Title","Door codes")]); e = [n for n in nodes() if n.c == "EditText"]; e and (d.click(*e[-1].mid), time.sleep(.5), type_("Garage 4471")); d.press("back"); tap("Save"); time.sleep(2); shot("vault saved"); sh("input keyevent HOME"); time.sleep(2); open_("vault"); shot("vault after restart"); log(sh("locksettings clear --old 1234"))
def terms():
    open_("terms"); fill([("Paste the email","We have updated our Terms of Service. By continuing to use the service you agree to binding arbitration and waive your right to a class action. Your subscription renews automatically each month at 14.99 unless you cancel at least 24 hours before renewal. We may share your data with advertising partners.")]); tap("Explain it"); time.sleep(6); shot("terms explained"); up(); shot("terms explained 2"); up(); shot("terms explained 3")
def reminder(): open_(None); tap("My stuff"); fill([("e.g. remind me","call Mum every Sunday at 6pm")]); tap("Set reminder", True); time.sleep(1); allow(); up(); shot("reminder set lower"); up(); shot("reminder rows"); tap("Remove"); time.sleep(1); shot("reminder removed"); tap("Recently deleted"); shot("deleted after reminder removed")
def autorun(): open_("autoruns"); tap("New receipts"); time.sleep(2); allow(); shot("autorun receipts"); up(); shot("autorun receipts 2"); tap("Test run"); time.sleep(3); allow(); time.sleep(25); shot("autorun test run"); up(); shot("autorun test run 2")
def counts(): open_(None); tap("My stuff"); d.click(695, 270); time.sleep(1.5); shot("results page"); back(); d.click(960, 270); time.sleep(1.5); shot("sheets page"); back(); d.click(170, 270); time.sleep(1.5); shot("helpers page"); back(); shot("back from helpers")
[step(f) for f in (invoice, mileage, pricelist, vault, terms, reminder, autorun, counts)]
