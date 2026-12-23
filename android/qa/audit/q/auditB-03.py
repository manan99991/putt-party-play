from aud import *
def voice(): open_("voice"); shot("voice first"); tap("Record"); allow(); time.sleep(5); shot("voice recording"); tap("Stop"); time.sleep(3); shot("voice stopped"); up(); shot("voice lower")
def translate():
    open_("translate"); shot("translate first"); field(); type_("Where is the train station?"); shot("translate typed"); tap("Translate", True); until(["Copy","Couldn't","connection"], 90); d.press("back"); shot("translate result"); tap("Camera") or tap("Photo"); allow(); shot("translate camera"); tap("Conversation") or tap("Talk"); shot("translate talk")
def safety():
    open_("safety"); shot("safety first"); field(); type_("USPS: Your package is on hold because of an unpaid fee of $1.99. Pay within 12 hours http://usps-redelivery.top/pay"); tap("Check it"); time.sleep(3); d.press("back") if d.info.get("currentPackageName") else None; shot("safety verdict"); up(); shot("safety verdict 2"); 
    for t in ("Link","Number","Phone","QR","History"): down(3); tap(t, wait=2, scroll=False) and shot("safety " + t)
def contacts():
    open_("contacts"); shot("contacts first"); allow(); time.sleep(3); shot("contacts allowed"); up(); shot("contacts 2"); up(); shot("contacts 3")
def light(): open_("flashlight"); shot("light first"); up(); shot("light 2"); up(); shot("light 3")
def findphone(): open_("findphone"); shot("findphone first"); up(); shot("findphone 2"); up(); shot("findphone 3"); down(4); tap("Turn on"); allow(); time.sleep(2); shot("findphone on"); sh("cmd statusbar expand-notifications"); time.sleep(1.5); shot("findphone notification"); sh("cmd statusbar collapse"); tap("Turn off")
def accident(): open_("accident"); shot("accident first"); up(); shot("accident 2"); up(); shot("accident 3"); up(); shot("accident 4"); tap("Make the report"); time.sleep(4); shot("accident report"); up(3); shot("accident report 2")
def measure(): open_("measure"); time.sleep(2); allow(); shot("measure first"); tap("photo"); time.sleep(2); shot("measure photo")
def gps(): open_("gpsdash"); allow(); shot("gps first"); up(); shot("gps 2"); up(); shot("gps 3")
def rest(): open_("rest"); shot("rest first"); up(); shot("rest 2"); up(); shot("rest 3")
def seeread(): open_("seeread"); shot("seeread first"); front(["letter.jpg"]); tap("From Photos") or tap("Photo"); allow(); pick(["letter.jpg"]); time.sleep(6); shot("seeread letter"); up(); shot("seeread letter 2"); down(3); tap("Magnify"); allow(); time.sleep(4); shot("seeread magnify"); tap("Describe"); time.sleep(4); shot("seeread describe")
def lens(): open_("lens"); shot("lens first")
def color(): front(["coffee.jpg"]); open_("colorvision"); shot("color first"); tap("Choose a photo"); allow(); pick(["coffee.jpg"]); time.sleep(5); shot("color picked"); up(); shot("color picked 2")
def files(): open_("fileviewer"); shot("fileviewer first"); tap("Open"); pick(["budget.xlsx"]); time.sleep(4); shot("fileviewer xlsx"); up(); shot("fileviewer xlsx 2")
[step(f) for f in (voice, translate, safety, contacts, light, findphone, accident, measure, gps, rest, seeread, lens, color, files)]
