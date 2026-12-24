#!/usr/bin/env python3
"""Medicine Reminders, Mood Diary and Sleep Sounds are either really in a release bundle or really not. Run from android/ after
bundleRelease.
  health_check.py        checks the build people get, the way gradle.properties sets it, with the store text and the console guide;
  health_check.py off    checks a build made with -PhealthTools=false, kept ready in case Google objects: nothing of theirs is left.
That each tool can be reached from every list is proved by the unit tests (HealthToolsTest, NoHealthToolsTest) and on a phone
(HealthOnDeviceTest, NoHealthOnDeviceTest)."""
import glob, re, sys, zipfile, xml.etree.ElementTree as ET
import health_words

A = "{http://schemas.android.com/apk/res/android}"
shipped = len(sys.argv) < 2
setting = re.search(r"^healthTools=(true|false)\s*$", open("gradle.properties").read(), re.M)
if not setting: sys.exit("health_check: gradle.properties doesn't say healthTools=true or false")
on = setting.group(1) == "true" if shipped else {"on": True, "off": False}[sys.argv[1]]
bad = []
cfg = glob.glob("app/build/generated/**/release/**/BuildConfig.java", recursive=True)
if not cfg: sys.exit("health_check: no release BuildConfig found")
if f"HEALTH_TOOLS = {str(on).lower()};" not in open(cfg[0]).read(): bad.append(f"HEALTH_TOOLS isn't {str(on).lower()} in the release build")

# 1. What's registered with the phone.
THEIRS = ("MedReceiver", "DiaryReceiver", "RestService", "BedtimeReceiver")
m = sorted(glob.glob("app/build/intermediates/merged_manifest*/release/**/AndroidManifest.xml", recursive=True))
if not m: sys.exit("health_check: no merged release manifest found")
there = {}
for e in ET.parse(m[0]).getroot().iter():
    n = e.get(A + "name") or ""
    if e.tag in ("receiver", "service", "activity", "provider", "activity-alias") and (n.split(".")[-1] in THEIRS or re.search(r"\.(meds|diary)\.", n)): there[n.split(".")[-1]] = e.get(A + "foregroundServiceType") or ""
    if "MEDIA_PLAYBACK" in n: there["MEDIA_PLAYBACK"] = ""
if on:
    bad += [f"manifest: {n} is missing" for n in THEIRS + ("MEDIA_PLAYBACK",) if n not in there]
    if set(there.get("RestService", "").split("|")) != {"mediaPlayback", "microphone"}: bad.append(f"manifest: RestService's type is {there.get('RestService')!r}, not what the form declares")
else: bad += [f"manifest: {n}" for n in there]

# 2. The finished bundle: their pictures, and sentences only they use (the "reminders have stopped" notice and the "not yet" answers have others).
SAID = """Medicine Reminders|Medicine reminders\0|Dose alerts with|Never miss a dose|did you take it?|Time to refill|Scan the label|Family & caregiver|Mood Diary|Mood diary\0|
How was your day?|Your month, looked back on|Sleep Sounds|Sleep sounds\0|Sleep timer|Night recorder|night recorder|Bedtime nudge|Time to wind down|Deep sleep|Snoring|snoring and|
Not a diagnosis|suits your symptoms|if you're unwell|Decode label|The label says it may contain|Sulphites|calories, not|Which type?|not a medical test|How high can you hear|
Read my mood|remember your pills|Hearing Boost|hearing professional|Health & energy|Not medical advice|com.tenzy.med.TAKEN|com.tenzy.diary.GOOD|tenzy-meds:|translations-health"""
SAID = [s.lstrip("\n") for s in SAID.split("|")]
# With the tools in, each must have its page, its alerts, its words and its picture, after the shrinker too.
NEED = ["Medicine Reminders", "Dose alerts with", "Family & caregiver", "com.tenzy.med.TAKEN", "Mood Diary", "com.tenzy.diary.GOOD", "Your month, looked back on",
        "Sleep Sounds", "Night recorder", "Bedtime nudge", "com.tenzy.rest.BEDTIME", "not a medical device", "not medical advice"]
ART = ["art_medreminder", "art_daydiary", "art_rest", "art_fy_dose", "translations-health"]
aab = sorted(glob.glob("app/build/outputs/bundle/release/*.aab"))
if not aab: sys.exit("health_check: no release bundle found")
dex, said, names = 0, set(), ""
with zipfile.ZipFile(aab[0]) as z:
    names = "\n".join(z.namelist())
    for n in z.namelist():
        if not on and re.search(r"(art_(medreminder|daydiary|rest|fy_dose)|(ic|card)_rest(_|\.)|translations-health)", n): bad.append(f"bundle has {n}")
        if n.endswith(".dex") or n.endswith("resources.pb") or n.endswith("translations.json"):
            data = z.read(n); dex += n.endswith(".dex")
            if n.endswith(".dex"): said |= {s for s in NEED if s.encode() in data}
            for s in [] if on else SAID:
                # In a .dex every string ends in a zero byte, so "...\0" means the whole string and not a part of a longer one.
                if s.endswith("\0") and not n.endswith(".dex"): s = '"' + s[:-1] + '"'
                if s.encode() in data: bad.append(f"{n} says {s.strip(chr(0))!r}")
if not dex: bad.append("no code found in the bundle to check")
if on: bad += [f"the code doesn't have {s!r}" for s in NEED if s not in said] + [f"the bundle doesn't have {a}" for a in ART if a not in names]

# 3. What people and Google are told has to match the build that ships.
if shipped:
    guide = open("../docs/PLAY-CONSOLE.md", encoding="utf-8").read(); privacy = open("../docs/privacy.html", encoding="utf-8").read()
    texts = {f: open(f, encoding="utf-8").read() for f in glob.glob("fastlane/metadata/android/*/*.txt")}
    news = {f: open(f, encoding="utf-8").read() for f in glob.glob("fastlane/metadata/android/*/changelogs/*.txt")}
    if on:
        if "| Health apps | Medication and treatment management; Mental and behavioral health; Sleep management |" not in guide: bad.append("docs/PLAY-CONSOLE.md doesn't declare the three health categories")
        full = texts.get("fastlane/metadata/android/en-US/full_description.txt", "")
        for s in ("Reminders for birthdays, bills and medicines", "Sleep Sounds", "not a medical device"):
            if s not in full: bad.append(f"the store text doesn't say {s!r}")
        for s in ("not a medical device", "edicines", "mood notes", "night recordings"):
            if s not in privacy: bad.append(f"the privacy page doesn't say {s!r}")
        for f, t in {**news, **texts, "docs/privacy.html": privacy}.items():
            if re.search(r"not in this version|has no (medicine|health)|reminders have stopped", t): bad.append(f"{f} still says the health tools are gone")
    else:
        WORDS = re.compile(r"\b(medic\w*|pills?|doses?|mood\w*|diary|sleep\w*|snor\w*|bedtime|health\w*|doctor|pharmac\w*|symptom\w*|stress|relax\w*|meditat\w*|calorie\w*|fitness|wellness)\b", re.I)
        for f, t in texts.items(): bad += [f"{f} says {w!r}" for w in WORDS.findall(t)]
        for f, t in news.items(): bad += [f"{f}: {l.strip()!r}" for l in t.splitlines() if WORDS.search(l) and "not in this version" not in l]     # "what's new" may only say that they're gone
        if "| Health apps | **My app does not have any health features**" not in guide: bad.append("docs/PLAY-CONSOLE.md declares health features")

if bad: print(f"HEALTH CHECK (tools {'in' if on else 'out'}):"); [print("  ", b) for b in sorted(set(bad))]; sys.exit(1)
print(f"OK: Medicine Reminders, Mood Diary and Sleep Sounds are {'in' if on else 'not in'} the bundle ({dex} code files) and its manifest" + (", and the store text, privacy page and console guide say the same" if shipped else ""))
if not on: health_words.main()          # the build kept ready without them: no health word in what it says, in any of the nine languages. (The build that ships has the tools, and their words.)
