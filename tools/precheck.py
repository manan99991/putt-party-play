#!/usr/bin/env python3
"""Checks that catch the mistakes that cost a whole CI round trip, in seconds, before a push.
Run: python3 tools/precheck.py   (exit 1 on any problem)

1. Share-sheet target: every type the share extension's files use must be defined in a file that target compiles
   (project.yml lists them by hand), or in its stand-ins (ShareExtension/EngineShims.swift).
2. Swift patterns that never compile: `if let (a, b) =`, `guard let (a, b) =`, `await` inside `&&`/`||`/`??`
   right-hand sides, `try await` inside an autoclosure.
3. Brace balance per file.
4. Every L("…") literal has a translation entry (warning only).
"""
import re, sys, glob, json, os
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ios = os.path.join(root, "ios")
bad = []

def strip(src):
    # One left-to-right pass (strings, raw strings, comments) — separate regex passes mistook "/#" in an
    # ordinary string for the start of a raw string.
    import members_check as _mc
    return _mc.strip(src)

files = glob.glob(os.path.join(ios, "**", "*.swift"), recursive=True)
code = {f: open(f, encoding="utf-8").read() for f in files}
clean = {f: strip(s) for f, s in code.items()}

decl = re.compile(r'^(?:(?:public|private|fileprivate|internal|final|@MainActor)\s+)*(?:enum|struct|class|protocol|actor|typealias)\s+([A-Z]\w*)', re.M)
defs = {}
for f, s in clean.items():
    for m in decl.finditer(s):
        defs.setdefault(m.group(1), set()).add(f)

# 1. share extension membership
proj = open(os.path.join(ios, "project.yml")).read()
sec = proj[proj.index("  ShareExtension:"):proj.index("  StickyWidget:")]
src_block = sec[sec.index("sources:"):sec.index("entitlements:")]
paths = [l.strip()[2:].strip() for l in src_block.splitlines() if l.strip().startswith("- ")]
members = set()
for pth in paths:
    full = os.path.join(ios, pth)
    if os.path.isdir(full):
        members |= {f for f in files if f.startswith(full + os.sep)}
    else:
        members.add(full)
member_defs = set()
anydecl = re.compile(r'\b(?:enum|struct|class|protocol|actor|typealias)\s+([A-Z]\w*)')
for f in members:
    for m in anydecl.finditer(clean.get(f, "")):
        member_defs.add(m.group(1))
member_defs |= set(re.findall(r'\bextension\s+([A-Z]\w*)', " ".join(clean.get(f, "") for f in members)))
app_types = {t for t, fs in defs.items() if fs and not (fs & members)}
for f in sorted(members):
    s = clean.get(f, "")
    used = set(re.findall(r'\b([A-Z]\w+)\s*(?:\.|\(|<|:|\])', s))
    for t in sorted(used & app_types - member_defs):
        bad.append(f"share extension: {os.path.relpath(f, ios)} uses {t}, defined only in {', '.join(os.path.relpath(x, ios) for x in defs[t])} — add that file to ShareExtension sources in project.yml or a stand-in in EngineShims.swift")

# 1c. Top-level functions too (L(...) for translations was missed once): a free function a share-extension file calls
# must be defined in a file that target compiles.
topfn = re.compile(r'^(?:@\w+\s+)*(?:private\s+|fileprivate\s+|internal\s+|public\s+)?func\s+(\w+)\s*[(<]', re.M)
fn_defs = {}
for f, s2 in clean.items():
    for m in topfn.finditer(s2): fn_defs.setdefault(m.group(1), set()).add(f)
member_fns = {n for n, fs in fn_defs.items() if fs & members}
app_fns = {n for n, fs in fn_defs.items() if not (fs & members)}
for f in sorted(members):
    # Calls inside string interpolation count too ("\\(L("Page"))"), so only comments are stripped here.
    s2 = re.sub(r'/\*[\s\S]*?\*/', '', re.sub(r'//[^\n]*', '', code.get(f, "")))
    for n in sorted(app_fns - member_fns):
        if re.search(r'(?<![\w.])' + re.escape(n) + r'\(', s2):
            bad.append(f"share extension: {os.path.relpath(f, ios)} calls {n}(), defined only in {', '.join(os.path.relpath(x, ios) for x in fn_defs[n])} — add that file to ShareExtension sources in project.yml")

import sys as _s0; _s0.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
# 1b. stand-ins must have every member the extension's files call: `VideoEngine.run` used by SizeTarget (compiled
# into the share extension) must exist on the VideoEngine stand-in, not only on the app's VideoEngine.
shims = os.path.join(ios, "ShareExtension", "EngineShims.swift")
if os.path.exists(shims):
    import members_check as _mc
    shim_src = _mc.strip(open(shims, encoding="utf-8").read())
    shim_owned = _mc.enclosing_types(shim_src)
    shim_types = set(re.findall(r'\b(?:enum|struct|class|actor)\s+(\w+)', shim_src))
    for f in sorted(members):
        if f == shims: continue
        s2 = clean.get(f, "")
        own_types = set(re.findall(r'\b(?:enum|struct|class|actor|extension)\s+(\w+)', s2))
        for m in re.finditer(r'(?<![\w.])([A-Z]\w+)\.([a-z_]\w*)\s*\(', s2):
            t, mem = m.group(1), m.group(2)
            if t in shim_types and t not in own_types and t not in member_defs - shim_types and not (mem in shim_owned and t in shim_owned[mem]):
                bad.append(f"share extension: {os.path.relpath(f, ios)} calls {t}.{mem}, but the {t} stand-in in EngineShims.swift has no {mem}")

# 2. patterns that never compile
pats = [
    (r'(&&|\|\||\?\?)[\s(]*(try[?!]?\s+)?await\b', "`await` on the right of &&, || or ?? — move it into a `let` first"),
    (r'\bXCT(?:Unwrap|Assert\w*)\((?:try\s+)?await\b', "`await` inside an XCTest assertion (it's an autoclosure) — move it into a `let` first"),
]
for f, s in clean.items():
    for pat, why in pats:
        for m in re.finditer(pat, s):
            line = s[:m.start()].count("\n") + 1
            bad.append(f"{os.path.relpath(f, ios)}:{line}: {why}")
    # 3. braces: the open/close difference must not change from the last pushed version (string
    # interpolation makes the raw count fuzzy, so compare like with like).
    import subprocess
    rel = os.path.relpath(f, root)
    old = subprocess.run(["git", "show", f"origin/handytools:{rel}"], cwd=root, capture_output=True, text=True).stdout
    for o, c in (("{", "}"), ("(", ")")):
        now = s.count(o) - s.count(c)
        before = (strip(old).count(o) - strip(old).count(c)) if old else 0
        if now != before:
            # A push that slipped through with a broken file must be repairable: going back to the balance the
            # file had in one of the few versions before it is a repair, not a new imbalance.
            earlier = []
            for back in range(1, 4):
                prev = subprocess.run(["git", "show", f"origin/handytools~{back}:{rel}"], cwd=root, capture_output=True, text=True).stdout
                if prev: earlier.append(strip(prev).count(o) - strip(prev).count(c))
            if now in earlier:
                continue
            bad.append(f"{os.path.relpath(f, ios)}: '{o}{c}' balance changed ({before} → {now}) — a missing or extra {o if now > before else c}")

# 2b. a single-# raw string that contains "# closes early (#"href="#x"# ends at href=") — and a guard whose
# else-block is followed by ", name = value" (only a let/var list can continue with a comma).
for f in clean:
    for n, ln in enumerate(open(f, encoding="utf-8").read().split("\n"), 1):
        for m in re.finditer(r'(?<![#"])#"', ln):
            close = ln.find('"#', m.end())
            if close >= 0 and close + 2 < len(ln) and re.match(r'[\w\\<"/]', ln[close + 2]):
                bad.append(f"{os.path.relpath(f, ios)}:{n}: raw string #\"…\"# has a \"# inside it, so it ends early — use ##\"…\"## or a normal string")
        if re.match(r'\s*guard\b', ln) and re.search(r'\}\s*,\s*\w+\s*=', ln):
            bad.append(f"{os.path.relpath(f, ios)}:{n}: ', name = …' after a guard's else block doesn't compile — move it into the let above")

# 2c. `Type.member` where the member exists but on another type (ChainMedia.x when x is Transcriber's) — changed lines only.
import sys as _sys; _sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import members_check
bad += members_check.check(root, ios)

# 2d. The same type declared twice in one target (a test class added under a name another file already uses) —
# a whole CI compile round was lost to this on 21 Nov. Private/fileprivate types may repeat across files.
topdecl = re.compile(r'^(?!\s)(?:@\w+\s+)*(?:(public|internal|final|open)\s+)*(?:final\s+)?(class|struct|enum|actor|protocol)\s+([A-Z]\w*)', re.M)
for target in ("HandyTools", "HandyToolsTests", "HandyToolsUITests", "ShareExtension"):
    seen = {}
    for f, s2 in clean.items():
        if os.path.relpath(f, ios).split(os.sep)[0] != target: continue
        for m in topdecl.finditer(s2):
            seen.setdefault(m.group(3), []).append(os.path.relpath(f, ios))
    for name, fs in seen.items():
        if len(set(fs)) > 1:
            bad.append(f"{target}: {name} is declared in {', '.join(sorted(set(fs)))} — rename one")

# 3z. No file built inside a Share button (27 Nov: the table result went blank). A ShareLink's item is rebuilt on every
# redraw, and opening or closing the Share sheet redraws — so an encoder in it re-zips / re-encodes / re-writes the
# whole file each time. Hand it rows (XLSXFile(rows:)), ImageBytes, or a file made once in .task.
heavy = re.compile(r'ShareLink\(item:[^\n]*(XLSXWriter\.workbook\(|\.jpegData\(|\.pngData\(|\.write\(to:)')
for f, s in code.items():
    if "/HandyTools/" not in f: continue
    for n, line in enumerate(s.splitlines(), 1):
        if heavy.search(line):
            bad.append(f"{os.path.relpath(f, ios)}:{n}: a file is built inside a ShareLink — it's rebuilt on every redraw; make it once (see XLSXFile(rows:), ImageBytes)")

# 4. translations
tr = json.load(open(os.path.join(ios, "HandyTools", "translations.json")))
miss = set()
for f, s in code.items():
    if "/HandyTools/" not in f: continue
    for m in re.finditer(r'\bL\("((?:[^"\\]|\\.)*)"\)', s):
        k = m.group(1)
        if "\\(" in k: continue
        k = k.replace('\\"', '"').replace("\\\\", "\\")
        if k.strip() and k not in tr and not re.fullmatch(r"[\W\d]*|[A-Za-z]{1,4}|[a-z./]+", k): miss.add(k)

# A translation that is there but empty would show a blank label in that language.
LANGS = ["de", "es", "fr", "hi", "it", "ja", "pt", "zh"]
for k, v in tr.items():
    gaps = [l for l in LANGS if not str(v.get(l, "")).strip()]
    if gaps: bad.append(f"translations.json: \"{k[:60]}\" has no {', '.join(gaps)} text")

# 5. No hidden tools: every tool that can be handed something must be offered for it in "What to do with it"
# (ToolHandoff.tools), and a tool whose picker takes videos must be on the video list — a tool nobody can reach
# from what they're holding is a wasted tool.
th = open(os.path.join(ios, "HandyTools", "Engines", "ToolHandoff.swift")).read()
lists = {}
for m in re.finditer(r'case ((?:\.\w+(?:, )?)+): return \[([^\]]*)\]', th):
    ids = re.findall(r'"(\w+)"', m.group(2))
    for k in re.findall(r'\.(\w+)', m.group(1)): lists[k] = ids
offered = {i for v in lists.values() for i in v}
for f, s in code.items():
    if "/HandyTools/Tools/" not in f: continue
    for m in re.finditer(r'\.handoff\("(\w+)"\)', s):
        tid = m.group(1)
        # Folded into another tool (4 Dec audit): reached from that tool's "Also in this tool", not offered on their own.
        if tid not in offered and tid not in ("funny",):
            bad.append(f"{os.path.basename(f)}: the {tid} tool takes a hand-off but ToolHandoff.tools never offers it")
# A tool whose own picker opens videos must take a video handed over, and be offered for videos.
app = open(os.path.join(ios, "HandyTools", "App.swift")).read()
view_id = {v: k for k, v in re.findall(r'case "(\w+)": (\w+)\(', app)}
for f, s in code.items():
    if "/HandyTools/Tools/" not in f or not re.search(r'allowedContentTypes: \[[^\]]*\.(movie|mpeg4Movie)\b', s): continue
    for v in re.findall(r'^struct (\w+View)\b', s, re.M):
        tid = view_id.get(v)
        # Soundboard on a video: "Give a video a funny voice" does it with every voice and puts the voice back on the video.
        if not tid or tid == "soundboard": continue
        if f'.handoff("{tid}")' not in s:
            bad.append(f"{os.path.basename(f)}: {tid} opens videos from its own picker but can't take the video someone is already holding (.handoff)")
        elif tid not in lists.get("video", []):
            bad.append(f"{os.path.basename(f)}: the {tid} tool opens videos but isn't on the video list in ToolHandoff.tools")

# 6. Taps land where they look (25 Nov: tapping the lower half of a photo in the photo picker picked the photo under
# it). A picture cropped with scaledToFill still takes taps over the part that's cut off, so the cropped square must
# also say where it can be tapped: .contentShape(...) right after the clip. Backgrounds sit behind and are exempt.
for f, s in code.items():
    if "/HandyTools/" not in f or f.endswith("Backgrounds.swift"): continue
    lines = s.split("\n")
    for i, l in enumerate(lines):
        if "scaledToFill()" not in l: continue
        for j in range(i, min(i + 13, len(lines))):
            seg = lines[j][lines[j].find("scaledToFill()"):] if j == i else lines[j]
            k = min([x for x in (seg.find(".clipShape("), seg.find(".clipped()")) if x >= 0], default=-1)
            if k < 0: continue
            rest = seg[k:] + "\n" + "\n".join(lines[j + 1:j + 3])
            if ".contentShape(" not in rest:
                bad.append(f"{os.path.relpath(f, ios)}:{j + 1}: a scaledToFill picture is clipped but not .contentShape(...) — taps on its cut-off part land on the next item")
            break

# 5 Dec (Manan): Home showed English in a Spanish Tenzy — strings kept in data (title:, line:, name: …) never reached
# translations.json because only L("…") literals were checked. Those are flagged too.
_data_miss = set()
for f, s in code.items():
    if "/HandyTools/" not in f or any(x in f for x in ("XLSXWriter", "Sample", "Seed", "Diagnostics")): continue
    for m in re.finditer(r'\b(title|line|name|subtitle|detail|why|blurb|label|hint|caption|headline|tip|note|placeholder|desc|understood|recommendation|greeting)\s*:\s*"((?:[^"\\]|\\.){3,})"', s):
        v = m.group(2)
        if "\\(" in v or not re.search(r"[A-Za-z]{3}", v) or re.match(r"^[a-z0-9_.\-]+$", v) or v.startswith("http"): continue
        if re.match(r"^CI[A-Z]", v) or re.match(r"^[A-Za-z]+(-[A-Za-z]+)+$", v): continue
        rv = re.sub(r"\\u\{([0-9A-Fa-f]+)\}", lambda x: chr(int(x.group(1), 16)), v.replace('\\"', '"'))
        if rv not in tr and v not in tr: _data_miss.add(rv)
# 11 Dec (Manan's iPhone in Spanish): every tool's "How to use" steps showed in English — the steps are a list passed
# to HowTo(…) and were never looked up. Every step must be in translations.json in all eight languages.
for f, s2 in code.items():
    if "/HandyTools/" not in f: continue
    for m in re.finditer(r'HowTo\("[^"]*",\s*\[(.*?)\]\)', s2, re.S):
        for v in re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(1)):
            rv = re.sub(r"\\u\{([0-9A-Fa-f]+)\}", lambda x: chr(int(x.group(1), 16)), v.replace('\\"', '"'))
            langs = tr.get(rv) or tr.get(v) or {}
            if any(not langs.get(l) for l in ("de", "es", "fr", "hi", "it", "ja", "pt", "zh")):
                bad.append(f"{os.path.relpath(f, ios)}: a How to use step has no translation in every language: {rv[:60]}")
# 11 Dec: L(cond ? "a" : "b") and L(["…", "…"][i]) look up both words at run time — both must be translated.
for f, s2 in code.items():
    if "/HandyTools/" not in f: continue
    vals = []
    for m in re.finditer(r'\bL\(\[([^\]]*)\]', s2): vals += re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(1))
    for m in re.finditer(r'\bL\([^"()]*\?\s*"((?:[^"\\]|\\.)*)"\s*:\s*"((?:[^"\\]|\\.)*)"\)', s2, re.S): vals += list(m.groups())
    for v in vals:
        if "\\(" in v or not re.search(r"[A-Za-z]{3}", v): continue
        rv = re.sub(r"\\u\{([0-9A-Fa-f]+)\}", lambda x: chr(int(x.group(1), 16)), v.replace('\\"', '"'))
        langs = tr.get(rv) or {}
        if any(not langs.get(l) for l in ("de", "es", "fr", "hi", "it", "ja", "pt", "zh")):
            bad.append(f"{os.path.relpath(f, ios)}: a word chosen at run time has no translation in every language: {rv[:60]}")
# 14 Dec: the share sheet carries its own short table (ios/ShareExtension/translations.json); it must hold every string the
# share sheet shows, with the app's own translations. tools/share_translations.py refreshes it.
sys.path.insert(0, os.path.join(root, "tools"))
import share_translations as _st
_want = _st.table()
_have_path = os.path.join(ios, "ShareExtension", "translations.json")
_have = json.load(open(_have_path, encoding="utf-8")) if os.path.exists(_have_path) else {}
if _have != _want:
    bad.append("ShareExtension/translations.json is out of date with the share sheet's strings: run python3 tools/share_translations.py")
for _k in _st.wanted():
    if any(not tr.get(_k, {}).get(l) for l in ("de", "es", "fr", "hi", "it", "ja", "pt", "zh")):
        bad.append(f"ShareExtension: \"{_k[:60]}\" has no translation in every language")
# 18 Dec (Manan: Scam Check Paste did nothing): the shared Paste control must accept a pasted screenshot, not only
# text. Guard against it regressing to text-only — that is exactly what silently ignored a pasted image.
_clip = next((s for f, s in code.items() if f.endswith("HandyTools/Clipboard.swift")), "")
_pm = re.search(r'struct\s+PasteTextButton\b.*?PasteButton\(supportedContentTypes:\s*\[([^\]]*)\]', _clip, re.S)
if not _pm:
    bad.append("precheck couldn't find PasteTextButton's supportedContentTypes in Clipboard.swift to verify it accepts a pasted image")
elif not any(t in _pm.group(1) for t in (".image", ".png", ".jpeg")):
    bad.append("PasteTextButton no longer accepts a pasted image (supportedContentTypes has no image type) — pasting a screenshot would do nothing again")

if _data_miss: print(f"! {len(_data_miss)} on-screen strings in data without translations:", "; ".join(sorted(_data_miss)[:10]))
for b in bad: print("✗", b)
if miss: print(f"! {len(miss)} strings without translations (run the translation pass):", "; ".join(sorted(miss)[:15]), "…" if len(miss) > 15 else "")
print("precheck:", "FAILED" if bad else "ok", f"({len(files)} files)")
sys.exit(1 if bad else 0)
