from aud import *
def keys(): d.press("back") if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown") else None
def voice(): open_("voice"); shot("voice first"); tap("Record", wait=3); allow(); time.sleep(5); shot("voice recording"); tap("Stop"); time.sleep(3); shot("voice stopped"); up(); shot("voice lower"); open_("voice"); up(2); shot("voice after restart")
def translate():
    open_("translate"); shot("translate first"); field(); type_("Where is the train station? I need a ticket to Rome."); keys(); shot("translate typed"); tap("Translate", True, nth=len(find("Translate", True)) - 1); shot("translate working"); until(["Speak","Couldn't","internet"], 120); shot("translate result"); up(); shot("translate result 2")
    front(["menu.jpg"]); open_("translate"); [tap(x, True, wait=1, scroll=False) and shot("translate tab " + x) for x in ("Camera","Photo","Talk","Conversation")]
    open_("translate"); tap("Camera", True, wait=2); tap("From Photos", wait=3) or tap("Photo", wait=2); allow(); pick(["menu.jpg"]); time.sleep(20); shot("translate menu"); up(); shot("translate menu 2")
def safety():
    open_("safety"); field(); type_("USPS: Your package is on hold because of an unpaid fee of $1.99. Pay within 12 hours http://usps-redelivery.top/pay"); keys(); tap("Check it"); time.sleep(4); shot("safety verdict"); up(); shot("safety verdict 2"); up(); shot("safety verdict 3")
    show("safety", "safety screenshot", "Scan a screenshot", ["scamtext.png"], ["What to do","No text"], shots=1)
def terms():
    d.set_clipboard("We have updated our Terms of Service. By continuing to use the service you agree to binding arbitration and waive your right to a class action. Your subscription renews automatically each month at $14.99 unless you cancel at least 24 hours before renewal. We may share your data with advertising partners. We can change prices at any time."); open_("terms"); tap("Paste", True); time.sleep(1); shot("terms pasted"); tap("Explain it"); time.sleep(6); shot("terms explained"); up(); shot("terms explained 2"); up(); shot("terms explained 3")
def contacts():
    for n, p in (("Jon Smith","6305550101"),("Jonathan Smith","6305550101"),("Mia Chen","6305550102"),("No Number","")):
        sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:"); i = re.findall(r"_id=(\d+)", sh("content query --uri content://com.android.contacts/raw_contacts --projection _id"))[-1]
        sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{i} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'{n}'"); p and sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{i} --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:{p} --bind data2:i:2")
    open_("contacts"); tap("Allow contacts access"); allow(); time.sleep(5); 
    for i in range(6): shot(f"contacts {i+1}"); up()
    open_("contacts"); time.sleep(3); field(); type_("Smith"); keys(); time.sleep(2); shot("contacts search"); tap("Jon Smith", True); time.sleep(2); shot("contact page"); up(); shot("contact page 2"); back(); shot("contacts after back")
def night(): open_("rest"); tap("Rain", True); time.sleep(2); shot("rest playing"); tap("Night recorder"); time.sleep(1); shot("rest night"); up(); shot("rest night 2"); open_(None); shot("home after rest")
def gps(): sh("emu geo fix -88.2 41.6"); subprocess.run(["adb","emu","geo","fix","-88.2","41.6"]); open_("gpsdash"); tap("Allow location"); allow(); time.sleep(5); shot("gps allowed"); up(2); shot("gps allowed 2"); down(3); tap("Park here"); time.sleep(4); shot("gps parked"); open_(None); shot("home parked")
[step(f) for f in (voice, translate, safety, terms, contacts, night, gps)]
