from aud import *
# Again with the right photo first in the picker each time.
def collage():
    show("collage", "collage", "Choose photos", ["person1.jpg","cat.jpg","coffee.jpg"], ["Make collage"], shots=1); tap("Make collage"); until("Save to Photos", 60); shot("collage ready"); tap("Save to Photos"); time.sleep(1); shot("collage saved"); tap("Share", True); sharesheet("collage"); shot("collage after share"); log(sh("ls -la /sdcard/Pictures /sdcard/Pictures/Tenzy* /sdcard/DCIM/* | tail -30"))
def faces():
    show("faceemoji", "faceemoji", "Choose a photo", ["person1.jpg"], ["face"], shots=1); tap("Done"); until("Save to Photos", 30); shot("faceemoji ready")
def stick():
    show("sticker", "sticker", "Choose photos", ["person1.jpg","cat.jpg"], ["Style","Couldn't"], 90, 3); down(3); tap("Animated"); time.sleep(6); shot("sticker animated"); tap("Share animated"); time.sleep(8); sharesheet("sticker")
def scenes(): show("scenes", "scenes", "Choose a photo of someone", ["person1.jpg"], ["Another one","needs a one-time"], 60, 3); tap("In jail"); time.sleep(5); shot("scenes jail")
def comic(): show("comicstrip", "comic2", "Choose photos", ["person1.jpg","cat.jpg"], ["Make comic"], shots=2); tap("Story · 9:16"); time.sleep(2); down(2); shot("comic story preview"); up(3); tap("Make comic"); time.sleep(4); down(2); shot("comic story made")
def park(): show("parksign", "park", "From Photos", ["parkingsign.jpg"], ["The rules","couldn't","Couldn't"])
def fix(): show("fixit", "fix", "From Photos", ["coffee.jpg"], ["What to do","could be","I couldn't"]); down(2); back(); shot("fix after one back")
def bill():
    show("billsplit", "bill", "From Photos", ["receipt3.jpg"], ["Who's paying","couldn't"], shots=1)
    for n in ("Ann","Ben"): field(); type_(n); d.press("back"); tap("Add", True)
    shot("bill people"); tap("ITALIAN"); tap("Ben", True); tap("HOT DOG"); up(2); shot("bill shares"); up(); shot("bill shares end")
def subs(): show("subfinder", "subs", "Pick statement", ["statement.png"], ["a year for","No subs"]); down(2); tap("How to cancel"); time.sleep(3); shot("subs cancel")
def inv(): show("inventory", "inv", "From Photos", ["coffee.jpg","cat.jpg"], ["What it is","insurance PDF"]); tap("Make the insurance"); time.sleep(4); shot("inv pdf"); open_("inventory"); shot("inv after restart")
def price(): show("pricecheck", "price", "From Photos", ["receipt1.jpg"], ["Found","Couldn't"], shots=2)
def terms(): show("terms", "terms", "Screenshots", ["scamtext.png"], ["words","Explain","What you can"], shots=1)
def cards(): show("safety", "safety shot", "Choose", ["scamtext.png"], ["What to do","scam"], shots=2)
[step(f) for f in (collage, faces, stick, scenes, comic, park, fix, bill, subs, inv, price, terms, cards)]
