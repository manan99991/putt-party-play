"""note.py file title: the short version of a part's results as one annotation on the job, readable through GitHub's API."""
import re, sys
lines = [re.sub(r"^PROOF (\d\d:\d\d:\d\d )?", "", l.rstrip("\n")) for l in open(sys.argv[1], errors="replace")]
done = sum(1 for l in lines if "Test Case" in l and "passed (" in l)
keep, seen = [], set()
for l in lines:
    if "Test Case" in l and ("passed (" in l or "started" in l): continue
    l = re.sub(r"/Users/\S*?/ios/", "", l)[:420]
    if l not in seen: seen.add(l); keep.append(l)
names = [re.search(r"-\[\S+?\.(\S+ \S+)\]", l).group(1) for l in lines if "Test Case" in l and "passed (" in l and re.search(r"-\[\S+?\.(\S+ \S+)\]", l)]
text = "\n".join([f"passed {done}"] + keep)[:38000] + "\nPASSED " + " | ".join(names)[:20000]
# GitHub keeps about 4 KB of one annotation, so it goes out in numbered pieces (at most ten a step).
size = 3900
for i in range(0, min(len(text), size * 10), size):
    body = text[i:i + size].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::notice title={sys.argv[2]} {i // size:02d}::{body}")
