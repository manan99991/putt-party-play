#!/usr/bin/env python3
"""What the finished release really asks for (every library's permissions included), checked against what the store listing
and Data safety form say. Run from android/ after bundleRelease; deps.txt is the release dependency list."""
import glob, re, sys, xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
FORBIDDEN = {
    "com.google.android.gms.permission.AD_ID": "the listing says no advertising ID",
    "android.permission.ACCESS_ADSERVICES_AD_ID": "no ads", "android.permission.ACCESS_ADSERVICES_ATTRIBUTION": "no ads",
    "android.permission.ACCESS_ADSERVICES_TOPICS": "no ads",
    "android.permission.ACCESS_BACKGROUND_LOCATION": "needs its own Play declaration, which hasn't been approved",
    "android.permission.USE_EXACT_ALARM": "only for alarm-clock and calendar apps",
    "android.permission.SCHEDULE_EXACT_ALARM": "only for alarm-clock and calendar apps",
    "android.permission.USE_FULL_SCREEN_INTENT": "only for calling and alarm apps",
    "android.permission.QUERY_ALL_PACKAGES": "needs its own Play declaration",
    "android.permission.MANAGE_EXTERNAL_STORAGE": "needs its own Play declaration",
    "android.permission.SYSTEM_ALERT_WINDOW": "no floating buttons ship",
    "android.permission.READ_SMS": "restricted", "android.permission.READ_CALL_LOG": "restricted",
}
# Every permission the release may ask for. A new one, ours or a library's, has to be justified in docs/PLAY-CONSOLE.md first.
ALLOWED = {"android.permission." + p for p in """ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION ACCESS_MEDIA_LOCATION ACCESS_NETWORK_STATE ACCESS_WIFI_STATE CAMERA CHANGE_WIFI_STATE
    FOREGROUND_SERVICE FOREGROUND_SERVICE_DATA_SYNC FOREGROUND_SERVICE_MEDIA_PLAYBACK FOREGROUND_SERVICE_MEDIA_PROCESSING FOREGROUND_SERVICE_MICROPHONE INTERNET NFC POST_NOTIFICATIONS READ_CONTACTS READ_EXTERNAL_STORAGE
    READ_MEDIA_IMAGES READ_MEDIA_VIDEO RECEIVE_BOOT_COMPLETED RECORD_AUDIO SET_WALLPAPER VIBRATE WAKE_LOCK WRITE_CONTACTS WRITE_EXTERNAL_STORAGE""".split()} | {
    "com.android.vending.BILLING", "com.google.android.apps.aicore.service.BIND_SERVICE", "com.tenzy.toolkit.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
# Foreground service types that docs/PLAY-CONSOLE.md declares. A new one needs a declaration and a video first.
FGS = {"microphone", "mediaPlayback", "dataSync", "mediaProcessing"}   # 25 Dec: Free up gigabytes (ReclaimService)
AD_LIBS = re.compile(r"play-services-ads|user-messaging-platform|admob|applovin|facebook\.android:audience|unity3d\.ads|ironsource|"
                     r"firebase-analytics|play-services-measurement|crashlytics|appsflyer|com\.adjust")

paths = [p for p in glob.glob("app/build/intermediates/merged_manifest*/release/**/AndroidManifest.xml", recursive=True)]
if not paths: sys.exit("manifest_check: no merged release manifest found")
root = ET.parse(sorted(paths)[0]).getroot()
perms = sorted({e.get(A + "name") for e in root.iter() if e.tag.startswith("uses-permission")})
print("== release permissions"); [print("  ", p) for p in perms]
bad = [f"{p}: {FORBIDDEN[p]}" for p in perms if p in FORBIDDEN]
bad += [f"{p}: not on the list of permissions we have a reason for" for p in perms if p not in ALLOWED and p not in FORBIDDEN]
print("== foreground services")
for s in root.iter("service"):
    t = s.get(A + "foregroundServiceType")
    if t:
        print("  ", s.get(A + "name"), t)
        n = int(t, 0) if re.fullmatch(r"0x[0-9a-fA-F]+|\d+", t) else None
        kinds = {k for k, bit in (("mediaPlayback", 2), ("location", 8), ("camera", 64), ("microphone", 128), ("dataSync", 1), ("mediaProcessing", 0x2000), ("specialUse", 1 << 30)) if n & bit} if n is not None else set(t.split("|"))
        bad += [f"foreground service type {k} isn't declared" for k in kinds - FGS]
for m in root.iter("meta-data"):
    if "gms.ads" in (m.get(A + "name") or ""): bad.append("an AdMob id is in the manifest")
sdk = root.find("uses-sdk")
if sdk is not None: print("== target SDK", sdk.get(A + "targetSdkVersion"))
try: deps = open("deps.txt").read()
except OSError: sys.exit("manifest_check: deps.txt is missing")
if "billing" not in deps: sys.exit("manifest_check: deps.txt doesn't look like a dependency list")
bad += sorted({"library: " + m.group(0) for m in AD_LIBS.finditer(deps)})
if bad: print("NOT ALLOWED:"); [print("  ", b) for b in bad]; sys.exit(1)
print("OK: no ads, no advertising ID, nothing undeclared")
