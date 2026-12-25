#!/usr/bin/env python3
"""Tenzy crash reports from Apple's own routes, through the App Store Connect API (no data from our servers; the app
still collects nothing). Prints only what a fix needs: when, which build, the exception, and the crashed thread's
frames. No device ids, no tester names, no comments. usage: crashes.py <bundle id> [build number]"""
import sys, os, json, re
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import devcert, tempfile
W = tempfile.mkdtemp()
def get(path):
    st, d = devcert.call("GET", path, None, W); return st, d
def main(bid, build=None):
    st, d = get(f"/v1/apps?filter[bundleId]={bid}")
    app = (d.get("data") or [{}])[0].get("id")
    if not app: print("CRASH| app not found", st); return
    st, d = get(f"/v1/apps/{app}/betaFeedbackCrashSubmissions?limit=20&sort=-createdDate")
    subs = d.get("data", []) if st < 300 else []
    print(f"CRASH| TestFlight crash submissions: {len(subs)} (status {st})")
    for s in subs:
        a = s.get("attributes", {})
        bn = a.get("buildBundleId") or ""
        print(f"CRASH| submission {a.get('createdDate','?')} build {a.get('buildNumber', '?')} {a.get('appPlatform','')}")
        st2, log = get(f"/v1/betaFeedbackCrashSubmissions/{s['id']}/crashLog")
        text = ((log.get("data") or {}).get("attributes") or {}).get("logText") or ""
        if not text: print(f"CRASH|   no log ({st2})"); continue
        keep(text)
    # Diagnostics (hangs, disk writes, launches) for the build, if any.
    if build:
        st, d = get(f"/v1/builds?filter[app]={app}&filter[version]={build}")
        for b in d.get("data", []):
            st3, sig = get(f"/v1/builds/{b['id']}/diagnosticSignatures")
            for g in sig.get("data", []):
                at = g.get("attributes", {}); print(f"CRASH| diagnostic {at.get('diagnosticType')} weight {at.get('weight')}: {at.get('signature','')[:200]}")
def keep(text):
    lines = text.splitlines(); out = []
    for l in lines:
        if re.match(r"(Exception Type|Exception Codes|Exception Reason|Termination Reason|Triggered by Thread|Crashed Thread|Application Specific Information|Version|Code Type|Incident)", l): out.append(l)
    crashed = None
    for i, l in enumerate(lines):
        if re.match(r"Thread \d+ Crashed", l): crashed = i; break
    if crashed is not None:
        for l in lines[crashed:crashed + 40]:
            if not l.strip(): break
            out.append(l)
    # Also the Last Exception Backtrace when present
    for i, l in enumerate(lines):
        if l.startswith("Last Exception Backtrace"):
            out += lines[i:i + 25]; break
    for l in out:
        if re.search(r"(?i)udid|serial|identifier:|beta identifier|anonUUID|Hardware Model|Device", l): continue
        print("CRASH|   " + l[:220])
if __name__ == "__main__": main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
