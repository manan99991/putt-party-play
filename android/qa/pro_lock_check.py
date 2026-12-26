"""Nothing but a subscription or the reviewers' code opens the Pro tools, and the code itself is nowhere in what we publish."""
import glob, re, sys
import xml.etree.ElementTree as ET
M = "app/src/main/java/com/handytools/app/"
src = open(M + "billing/ReviewerAccess.kt", encoding="utf-8").read()
bad = []
ship = re.search(r'SHIPPED = Secret\(\s*salt = "([0-9a-f]+)",\s*hash = "([0-9a-f]+)",\s*rounds = ([\d_]+),?\s*\)', src)
if not ship: bad.append("the shipped lock isn't a salt, a hash and a number of rounds")
else:
    if len(ship[1]) != 32 or len(ship[2]) != 64 or int(ship[3].replace("_", "")) < 600_000: bad.append("the shipped lock is weaker than agreed")
    if ship[2] in open("app/src/test/java/com/handytools/app/billing/ReviewerAccessTest.kt", encoding="utf-8").read(): bad.append("the shipped lock is the test's own")
# Made in one place, with the shipped lock; and opened in one place, the Settings entry.
code = {f: open(f, encoding="utf-8").read() for f in glob.glob(M + "**/*.kt", recursive=True)}
made = [f for f, s in code.items() if "ReviewerAccess(" in s and not f.endswith("ReviewerAccess.kt")]
if [f[len(M):] for f in made] != ["HandyApp.kt"] or "Secret(" in code[M + "HandyApp.kt"]: bad.append(f"the reviewers' lock is made somewhere else too: {made}")
typed = [f[len(M):] for f, s in code.items() if re.search(r"\baccess\.enter\(|reviewer\.enter\(", s)]
if typed != ["ui/SettingsScreen.kt"]: bad.append(f"the code can be entered from {typed}")
if "ReviewerAccess" in code[M + "billing/BillingManager.kt"] or "PremiumCache" in src: bad.append("the reviewers' code touches the subscription")
if not re.search(r"fun now\(\): Boolean = HandyApp\.instance\.billing\.isPremium\.value \|\| HandyApp\.instance\.reviewer\.isOpen\n", code[M + "Gating.kt"]): bad.append("something else opens the tools (Gating.kt)")
xml = glob.glob("app/build/test-results/testDebugUnitTest/*ReviewerAccessTest.xml")
if not xml: bad.append("the reviewers' lock wasn't tested")
else:
    r = ET.parse(xml[0]).getroot()
    if int(r.get("tests")) < 8 or any(int(r.get(k)) for k in ("failures", "errors", "skipped")): bad.append(f"the reviewers' lock tests: {dict(r.attrib)}")
if bad: print("PRO LOCK:"); [print("  ", b) for b in bad]; sys.exit(1)
print("OK: Pro opens with a subscription, or on one phone for 14 days with the reviewers' code")
