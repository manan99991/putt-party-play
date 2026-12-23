#!/usr/bin/env python3
"""The Play form says "no health features". This proves it on what is really shipped: the finished release bundle (code, words,
pictures), its merged manifest, and the store listing. Run from android/ after bundleRelease."""
import glob, re, sys, zipfile, xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
bad = []
cfg = glob.glob("app/build/generated/**/release/**/BuildConfig.java", recursive=True)
if not cfg: sys.exit("health_check: no release BuildConfig found")
if not re.search(r"HEALTH_TOOLS = false;", open(cfg[0]).read()): bad.append("HEALTH_TOOLS isn't false in the release build")

# 1. Nothing of theirs is registered with the phone.
GONE = ("MedReceiver", "DiaryReceiver", "RestService", "BedtimeReceiver")
m = sorted(glob.glob("app/build/intermediates/merged_manifest*/release/**/AndroidManifest.xml", recursive=True))
if not m: sys.exit("health_check: no merged release manifest found")
root = ET.parse(m[0]).getroot()
for e in root.iter():
    n = e.get(A + "name") or ""
    if e.tag in ("receiver", "service", "activity", "provider", "activity-alias") and (n.split(".")[-1] in GONE or re.search(r"\.(meds|diary)\.", n)): bad.append(f"manifest: {n}")
    if "MEDIA_PLAYBACK" in n: bad.append(f"manifest: {n}")

# 2. Their code and words aren't in the bundle. (The notice for people who had medicines saved, and the "not yet" answers, are
#    the only places that may name them; they use other sentences than these.)
SAID = """Medicine Reminders|Medicine reminders\0|Dose alerts with|Never miss a dose|did you take it?|Time to refill|Scan the label|Family & caregiver|Mood Diary|Mood diary\0|
How was your day?|Your month, looked back on|Sleep Sounds|Sleep sounds\0|Sleep timer|Night recorder|night recorder|Bedtime nudge|Time to wind down|Deep sleep|Snoring|snoring and|
Not a diagnosis|suits your symptoms|if you're unwell|Decode label|limit for heart health|Shellfish allergen|calories, not|Which type?|not a medical test|How high can you hear|
Read my mood|remember your pills|Hearing Boost|hearing professional|Health & energy|Not medical advice|com.tenzy.med.TAKEN|com.tenzy.diary.GOOD|tenzy-meds:|translations-health"""
SAID = [s.lstrip("\n") for s in SAID.split("|")]
aab = sorted(glob.glob("app/build/outputs/bundle/release/*.aab"))
if not aab: sys.exit("health_check: no release bundle found")
dex = 0
with zipfile.ZipFile(aab[0]) as z:
    for n in z.namelist():
        if re.search(r"(art_(medreminder|daydiary|rest|fy_dose)|(ic|card)_rest(_|\.)|translations-health)", n): bad.append(f"bundle has {n}")
        if n.endswith(".dex") or n.endswith("resources.pb") or n.endswith("translations.json"):
            data = z.read(n); dex += n.endswith(".dex")
            for s in SAID:
                # In a .dex every string ends in a zero byte, so "...\0" means the whole string and not a part of a longer one.
                if s.endswith("\0") and not n.endswith(".dex"): s = '"' + s[:-1] + '"'
                if s.encode() in data: bad.append(f"{n} says {s.strip(chr(0))!r}")
if not dex: bad.append("no code found in the bundle to check")

# 3. The store listing and what the console guide says to enter.
WORDS = re.compile(r"\b(medic\w*|pills?|doses?|mood\w*|diary|sleep\w*|snor\w*|bedtime|health\w*|doctor|pharmac\w*|symptom\w*|stress|relax\w*|meditat\w*|calorie\w*|fitness|wellness)\b", re.I)
for f in glob.glob("fastlane/metadata/android/*/*.txt"):
    for w in WORDS.findall(open(f, encoding="utf-8").read()): bad.append(f"{f} says {w!r}")
for f in glob.glob("fastlane/metadata/android/*/changelogs/*.txt"):      # "what's new" may only say that they're gone
    for line in open(f, encoding="utf-8"):
        if WORDS.search(line) and "not in this version" not in line: bad.append(f"{f}: {line.strip()!r}")
if "| Health apps | **My app does not have any health features**" not in open("../docs/PLAY-CONSOLE.md", encoding="utf-8").read(): bad.append("docs/PLAY-CONSOLE.md declares health features")

if bad: print("HEALTH FEATURES FOUND:"); [print("  ", b) for b in sorted(set(bad))]; sys.exit(1)
print(f"OK: no health tool in the bundle ({dex} code files), the manifest or the listing")
