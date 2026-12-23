from aud import *
# Everyday camera and money tools with real papers.
def P(route, label, button, files, wait, extra=()):
    open_(route); shot(label + " first"); up(); shot(label + " first lower"); down(2); tap(button); allow(); pick(files); until(wait, 45); time.sleep(3); shot(label + " result"); up(); shot(label + " result 2"); up(); shot(label + " result 3")
def fixit(): P("fixit", "fixit", "From Photos", ["coffee.jpg"], ["What to do","I couldn't","Something else","could be"]) ; back(); shot("fixit back once")
def fixit_list(): open_("fixit"); tap("Laundry") or tap("Router"); time.sleep(2); shot("fixit from list"); up(); shot("fixit from list 2")
def parksign(): P("parksign", "parksign", "From Photos", ["parkingsign.jpg"], ["The rules on this sign","Couldn't","No "])
def billsplit():
    P("billsplit", "billsplit", "From Photos", ["receipt3.jpg"], ["Who's paying","couldn't"]); down(3); field(); type_("Ann"); tap("Add", True); field(); type_("Ben"); tap("Add", True); d.press("back"); shot("billsplit people"); tap("ITALIAN"); up(2); shot("billsplit shares")
def subfinder(): P("subfinder", "subfinder", "Pick statement", ["statement.png"], ["a year for","No subscriptions"]); tap("How to cancel"); time.sleep(3); shot("subfinder cancel")
def inventory(): P("inventory", "inventory", "From Photos", ["coffee.jpg","cat.jpg"], ["What it is","Make the insurance"]); shot("inventory after")
def pricecheck(): open_("pricecheck"); shot("pricecheck first"); up(); shot("pricecheck 2"); up(); shot("pricecheck 3")
def terms():
    open_("terms"); shot("terms first"); tap("Screenshots"); allow(); pick(["scamtext.png"]); time.sleep(3); shot("terms picker"); open_("terms"); field(); type_("We've updated our Terms of Service. By continuing to use the service you agree to binding arbitration and waive your right to a class action. Your subscription renews automatically each month at $14.99 unless you cancel at least 24 hours before renewal. We may share your data with advertising partners."); tap("Explain it"); time.sleep(6); d.press("back"); shot("terms explained"); up(2); shot("terms explained 2")
[step(f) for f in (fixit, fixit_list, parksign, billsplit, subfinder, inventory, pricecheck, terms)]
