#!/usr/bin/env python3
"""Every crash or memory report written since a test step began — not only the app's newest three.

14 Dec: twice the app died in CI with nothing useful kept. The step looked only at ~/Library/Logs/DiagnosticReports/
HandyTools-*, newest three: it missed the FIRST crash (the cause — later ones are the aftermath), SpringBoard's own
report, and any JetsamEvent (a memory kill leaves one of those, never an app crash report).

Usage: crash_reports.py SINCE_EPOCH [DIR ...]
Lists every .ips in the report folders (default: the user's and the system's, with Retired/) modified since then,
oldest first, one line each; then the summary (tools/ips_summary.py) of the first and last app crash and the first
SpringBoard crash, and each memory report's biggest processes. Process names, exception codes and code symbols
only: nothing from the screen.
"""
import json, os, sys, glob, subprocess, datetime


def utc(ts):
    return datetime.datetime.fromtimestamp(ts, datetime.timezone.utc).strftime("%H:%M:%S")

since = float(sys.argv[1]) if len(sys.argv) > 1 and sys.argv[1].replace(".", "").isdigit() else 0
dirs = sys.argv[2:] or [os.path.expanduser("~/Library/Logs/DiagnosticReports"), "/Library/Logs/DiagnosticReports"]
here = os.path.dirname(os.path.abspath(__file__))

files = []
for d in dirs:
    for sub in ("", "Retired"):
        for p in glob.glob(os.path.join(d, sub, "*.ips")):
            try:
                m = os.path.getmtime(p)
            except OSError:
                continue
            if m >= since:
                files.append((m, p))
files.sort()


def load(path):
    try:
        raw = open(path, encoding="utf-8", errors="replace").read()
    except OSError as e:
        return {}, {}, str(e)
    head, _, body = raw.partition("\n")
    try:
        h = json.loads(head)
    except Exception:
        h = {}
    try:
        b = json.loads(body)
    except Exception:
        b = {}
    return h, b, ""


def line(m, path, h, b):
    t = utc(m)
    name = h.get("app_name") or h.get("name") or b.get("procName") or os.path.basename(path).split("-")[0]
    bug = str(h.get("bug_type", "?"))
    if bug == "298" or "JetsamEvent" in path:
        largest = b.get("largestProcess", "?")
        killed = [p.get("name", "?") + "(" + str(p.get("reason")) + ")" for p in b.get("processes", []) if p.get("reason")]
        return f"{t} JETSAM largest={largest} killed={', '.join(killed[:8]) or 'none listed'}"
    ex = b.get("exception") or {}
    term = b.get("termination") or {}
    what = " ".join(x for x in [ex.get("type", ""), ex.get("signal", ""), ex.get("subtype", "")] if x)
    if term.get("indicator") or term.get("namespace"):
        what += f" | termination {term.get('namespace', '')} {term.get('indicator', '')}".rstrip()
    return f"{t} {name} bug_type={bug} {what or '(no exception)'}  [{os.path.basename(path)}]"


print(f"== crash and memory reports since {utc(since) if since else 'ever'} (UTC), oldest first: {len(files)}")
app, board, jetsam = [], [], []
for m, p in files:
    h, b, err = load(p)
    if err:
        print("  unreadable", os.path.basename(p), err); continue
    print("  " + line(m, p, h, b))
    base = os.path.basename(p)
    if base.startswith("HandyTools"):
        app.append(p)
    elif base.startswith("SpringBoard"):
        board.append(p)
    if str(h.get("bug_type")) == "298" or "JetsamEvent" in base:
        jetsam.append((p, b))

pick = []
if app:
    pick.append(app[0])
    if app[-1] != app[0]:
        pick.append(app[-1])
if board:
    pick.append(board[0])
if pick:
    print("== first and last app crash, first SpringBoard crash")
    sys.stdout.flush()
    subprocess.run([sys.executable, os.path.join(here, "ips_summary.py")] + pick)

for p, b in jetsam[:3]:
    print("== memory report", os.path.basename(p))
    page = (b.get("memoryStatus") or {}).get("pageSize", 16384)
    procs = sorted(b.get("processes", []), key=lambda x: -(x.get("rpages") or 0))
    for x in procs[:10]:
        print(f"   {x.get('name', '?'):32s} {((x.get('rpages') or 0) * page) >> 20:6d} MB  {x.get('reason', '')}")
