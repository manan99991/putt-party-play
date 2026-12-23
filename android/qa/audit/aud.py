"""Driving the app from outside, as a person would: what's on screen comes from the accessibility tree and the picture."""
import os, re, subprocess, time, json, traceback
import xml.etree.ElementTree as ET
import uiautomator2 as u2
PKG = "com.tenzy.toolkit"; ACT = PKG + "/com.handytools.app.MainActivity"; OUT = os.environ.get("OUT", "/tmp/out")
d = u2.connect(); d.settings["wait_timeout"] = 3; k = [0]; seen = [""]
def sh(c, t=60): r = subprocess.run(["adb", "shell", c], capture_output=True, text=True, timeout=t); return (r.stdout + r.stderr).strip()
def log(*a): print(*a, flush=True)
class N:
    def __init__(s, e):
        g = e.attrib; s.t = g.get("text", ""); s.d = g.get("content-desc", ""); s.c = g.get("class", "").split(".")[-1]; s.click = g.get("clickable") == "true"; s.scroll = g.get("scrollable") == "true"
        s.b = tuple(map(int, re.findall(r"-?\d+", g.get("bounds", "0 0 0 0")))); s.pkg = g.get("package", ""); s.on = g.get("enabled") == "true"; s.sel = g.get("selected") == "true" or g.get("checked") == "true"
    @property
    def mid(s): return ((s.b[0] + s.b[2]) // 2, (s.b[1] + s.b[3]) // 2)
    @property
    def w(s): return s.t or s.d
def nodes():
    for _ in range(3):
        try: return [N(e) for e in ET.fromstring(d.dump_hierarchy()).iter("node")]
        except Exception as x: err = x; time.sleep(1)
    log("  !! dump failed", err); return []
def words(ns=None): return [n.w for n in (ns or nodes()) if n.w and n.pkg != "com.android.systemui"]
def checks(ns):
    """Faults a screen shows on its own: small touch targets, sideways scrolling, things off the edge."""
    app = [n for n in ns if n.pkg == PKG]; out = []
    for n in app:
        w, h = n.b[2] - n.b[0], n.b[3] - n.b[1]
        if n.click and 0 < min(w, h) < 105: out.append(f"small {w}x{h} '{n.w[:30]}' @{n.b}")
        if n.c == "HorizontalScrollView": out.append(f"sideways @{n.b}")
    return out[:8]
def shot(name, quiet=False):
    k[0] += 1; f = f"{OUT}/{k[0]:03d}-{re.sub('[^A-Za-z0-9]+', '-', name)[:40]}.png"
    with open(f, "wb") as o: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=o)
    if not quiet:
        ns = nodes(); log(f"[{k[0]:03d}] {name}: " + " | ".join(words(ns))[:1800]); [log("    ~", c) for c in checks(ns)]
    c = crash()
    if c: log("  !!! CRASH", c)
def crash():
    s = sh("logcat -d -b crash -v brief | tail -40"); new = s if s != seen[0] else ""; seen[0] = s; return new if "FATAL" in new or "ANR" in new else ""
def find(w, exact=False, clicky=False, ns=None):
    ns = [n for n in (ns or nodes()) if n.pkg != "com.android.systemui"]; lw = w.lower()
    hit = [n for n in ns if (n.w.lower() == lw or n.d.lower() == lw or n.t.lower() == lw)] or ([] if exact else [n for n in ns if lw in n.t.lower() or lw in n.d.lower()])
    if clicky: hit = [n for n in hit if n.click] or hit
    return hit
def tap(w, exact=False, nth=0, wait=6, settle=1.2, scroll=True):
    end = time.time() + wait
    while True:
        h = find(w, exact)
        if len(h) > nth: d.click(*h[nth].mid); time.sleep(settle); return True
        if time.time() > end: break
        time.sleep(.6)
    if scroll:
        for _ in range(6):
            d.swipe(540, 1700, 540, 900, .2); time.sleep(.6); h = find(w, exact)
            if len(h) > nth: d.click(*h[nth].mid); time.sleep(settle); return True
    log(f"  ?? no '{w}' on screen"); return False
def has(w): return bool(find(w))
def until(w, t=60, gone=False):
    s = time.time(); ws = [w] if isinstance(w, str) else w
    while time.time() - s < t:
        ns = nodes()
        for x in ws:
            if bool(find(x, ns=ns)) != gone: log(f"  .. '{x}' {'gone' if gone else 'there'} after {time.time()-s:.0f}s"); return x
        time.sleep(1.5)
    log(f"  ?? '{ws}' never {'went' if gone else 'came'} in {t}s"); return None
def type_(text, enter=False):
    ok = False
    try: d(focused=True).set_text(text, timeout=3); time.sleep(.5); ok = text[:12] in " ".join(n.t for n in nodes() if n.c == "EditText")
    except Exception as x: log("  set_text:", str(x)[:80])
    if not ok:
        sh("input text '" + text.replace("'", "").replace(" ", "%s").replace("$", "").replace("&", "and").replace("(", "").replace(")", "") + "'"); time.sleep(.8)
        log("  typed by keys:", text[:12].split(" ")[0] in " ".join(n.t for n in nodes() if n.c == "EditText"))
    if enter: d.press("enter"); time.sleep(1)
def field(i=0):
    f = [n for n in nodes() if n.c == "EditText"]
    if len(f) > i: d.click(*f[i].mid); time.sleep(.8); return True
    log("  ?? no box to type in"); return False
def back(): d.press("back"); time.sleep(1.2)
def up(n=1):
    for _ in range(n): d.swipe(540, 1750, 540, 650, .25); time.sleep(.7)
def down(n=1):
    for _ in range(n): d.swipe(540, 700, 540, 1800, .25); time.sleep(.7)
def allow(times=3):
    for _ in range(times):
        ns = nodes(); h = [n for n in ns if n.w in ("While using the app", "Allow", "Allow all", "Only this time") and n.click]
        if not h: return
        log("  permission asked:", " / ".join(words(ns))[:200]); d.click(*h[0].mid); time.sleep(1.5)
def stop(): sh(f"am force-stop {PKG}; am force-stop com.google.android.documentsui"); time.sleep(.6)
def seen_welcome():
    sh(f"run-as {PKG} sh -c 'mkdir -p shared_prefs; echo \"<map><boolean name=\\\"seen\\\" value=\\\"true\\\" /></map>\" > shared_prefs/onboarding.xml'")
def open_(route=None, pro=True, fresh=True):
    """Pro is the debug build's own preview switch (route homepro), as the screenshot runs use it."""
    if fresh: stop()
    if pro: sh(f"am start -W -n {ACT} --es route homepro"); time.sleep(2.5)
    else: sh(f"am start -W -n {ACT}"); time.sleep(2.5)
    if route: sh(f"am start -W -n {ACT} --es route {route}"); time.sleep(2)
def media(name):
    s = sh("content query --uri content://media/external/file --projection _id:_display_name:media_type"); m = re.search(r"_id=(\d+), _display_name=" + re.escape(name) + r", media_type=(\d)", s)
    return f"content://media/external/{ {'1': 'images', '2': 'audio', '3': 'video'}.get(m[2], '') }/media/{m[1]}" if m and m[2] in "123" else (f"content://media/external/file/{m[1]}" if m else None)
def share(name, mime, pro=True):
    open_(None, pro); u = media(name); r = sh(f"am start -W -a android.intent.action.SEND -t {mime} --eu android.intent.extra.STREAM {u} --grant-read-uri-permission -n {ACT}"); time.sleep(3); log("shared", name, u, r.splitlines()[-1:] )
def pick(names, done=("Add", "Select", "Open", "Done")):
    """In whichever picker opened: the phone's photo picker (by place, newest first) or Files (by name)."""
    time.sleep(2); ns = nodes(); pk = {n.pkg for n in ns}; docs = any("documentsui" in p for p in pk); photo = any("media.module" in p or "photopicker" in p for p in pk)
    log("  picker:", "Files" if docs else "photos" if photo else f"none ({pk})", "|", " / ".join(words([n for n in ns if "launcher" not in n.pkg]))[:260])
    if not docs and not photo: return False
    if docs:
        first = True
        for n in names:
            if not find(n, True):
                tap("Search", wait=2, scroll=False); time.sleep(.8); sh("input text '" + n.split(".")[0] + "'"); sh("input keyevent 66"); time.sleep(3)
            h = [x for x in find(n) if x.c != "EditText" and "Preview" not in x.d]
            if not h: log("  ?? not in Files:", n, "|", " / ".join(words())[:200]); continue
            if len(names) > 1 and first: d.long_click(*h[0].mid, .9)
            else: d.click(*h[0].mid)
            first = False; time.sleep(1.2)
        if len(names) > 1:
            log("  after picking:", " / ".join(words())[:200]); any(find(x, True) and tap(x, True, wait=1, scroll=False) for x in ("Select", "SELECT", "Open", "OPEN"))
    else:
        tiles = [n for n in ns if n.d.startswith(("Photo", "Video")) and n.b[3] - n.b[1] > 150]
        for t in tiles[:len(names)]: d.click(*t.mid); time.sleep(.6)
        for x in done:
            h = [n for n in nodes() if n.w.startswith(x) and n.pkg != PKG and n.click]
            if h: log("  pressed", h[0].w); d.click(*h[0].mid); break
    time.sleep(2.5); return True
def step(fn):
    try: log(f"\n#### {fn.__name__}"); fn()
    except Exception: log("  XX", traceback.format_exc()[-900:]); shot(fn.__name__ + " broke", True)
def pull(pat):
    """Copies of what the app itself has kept (debug build), to open and check here."""
    return sh(f"run-as {PKG} sh -c 'ls -la {pat}'")
_t = [0]
def front(names):
    """Makes these the newest photos, first name first, so they are the first tiles in the phone's photo picker."""
    for n in reversed(names):
        _t[0] += 1; p = "/storage/emulated/0/" + ("Movies" if n.endswith(".mp4") else "Pictures") + "/Audit/" + n
        sh(f"touch -m -d @$(( $(date +%s) + {_t[0]} )) {p} || touch {p}; content call --uri content://media --method scan_file --arg {p}"); time.sleep(1.1)
def show(route, label, button, files, wait, t=45, shots=3):
    front(files); open_(route); shot(label + " first"); tap(button); allow(); pick(files); until(wait, t); time.sleep(3)
    for i in range(shots): shot(f"{label} result {i+1}"); up()
def sharesheet(label):
    time.sleep(2.5); ns = nodes(); log("  share sheet:", " | ".join(words(ns))[:400]); shot(label + " share sheet", True); back()
