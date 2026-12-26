#!/usr/bin/env python3
"""Since 24 Dec also CallKit (App Review, guideline 5) and the background location mode (2.5.4), in the source and in the built app.
Fails when anything that tracks, advertises or collects comes into the app: an ad SDK, the tracking prompt or its Info.plist words, the
advertising identifier, online cartoon art, or a privacy manifest that says otherwise. The App Privacy label says "no data collected".
With a folder as argument, the built app in it is looked through too."""
import pathlib, plistlib, re, sys
root = pathlib.Path(__file__).resolve().parents[2] / "ios"
WORDS = r"AppTrackingTransparency|ATTrackingManager|NSUserTrackingUsageDescription|requestTrackingAuthorization|AdSupport|ASIdentifierManager|advertisingIdentifier|GoogleMobileAds|GADMobileAds|GADApplicationIdentifier|GADBannerView|SKAdNetwork(?:Items|Identifier)|AppLovinSDK|UnityAds|FBAudienceNetwork|FBSDKCoreKit|IronSource|FirebaseAnalytics|GoogleAppMeasurement|AppsFlyer|AdjustSdk|UserMessagingPlatform|CallKit|CXCall(?:Observer|Controller|DirectoryManager)|CXProvider"
bad = []
for d in ("HandyTools", "ShareExtension", "Shared", "StickyWidget"):
    for f in sorted((root / d).rglob("*")):
        if f.suffix not in (".swift", ".plist", ".xcprivacy", ".entitlements", ".m", ".h", ".strings"): continue
        t = re.sub(r"/\*.*?\*/", "", f.read_text(errors="ignore"), flags=re.S)
        for n, line in enumerate(t.split("\n"), 1):
            m = re.search(WORDS, line.split("//")[0] if f.suffix in (".swift", ".m", ".h") else line)
            if m: bad.append(f"{f.relative_to(root)}:{n}: {m[0]}")
for n, line in enumerate((root / "project.yml").read_text().split("\n"), 1):
    m = re.search(WORDS, line.split("#")[0])
    if m: bad.append(f"project.yml:{n}: {m[0]}")
modes = next((l.split("#")[0] for l in (root / "project.yml").read_text().split("\n") if "UIBackgroundModes:" in l), "")
if "location" in modes or not modes: bad.append("project.yml: UIBackgroundModes has location, or can't be read")
for f in sorted((root / "HandyTools").rglob("*.swift")):
    for n, line in enumerate(f.read_text(errors="ignore").split("\n"), 1):
        if re.search(r"allowsBackgroundLocationUpdates\s*=\s*true|CLBackgroundActivitySession\(|CLServiceSession\(", line.split("//")[0]): bad.append(f"{f.relative_to(root)}:{n}: needs the background location mode, which the app doesn't have")
art = (root / "HandyTools/Engines/CartoonMaker.swift").read_text()
if not re.search(r"static let onlineArtOn = false\b", art): bad.append("CartoonMaker.onlineArtOn isn't false")
manifests = [p for p in root.rglob("PrivacyInfo.xcprivacy") if not {"DD", "Packages", "SourcePackages", ".build"} & set(p.parts)]
if len(manifests) < 3: bad.append(f"only {len(manifests)} privacy manifests (app, Share sheet, widget)")
for p in manifests:
    d = plistlib.loads(p.read_bytes())
    if d.get("NSPrivacyTracking") is not False or d.get("NSPrivacyTrackingDomains") or d.get("NSPrivacyCollectedDataTypes") != []: bad.append(f"{p.relative_to(root)}: says it tracks or collects")
if len(sys.argv) > 1:
    apps = list(pathlib.Path(sys.argv[1]).rglob("HandyTools.app"))
    if not apps: bad.append(f"no built app in {sys.argv[1]}")
    for app in apps:
        for f in app.rglob("*"):
            if not f.is_file() or "XCTest" in str(f) or ".xctest" in str(f): continue
            if f.name == "Info.plist":
                if "location" in plistlib.loads(f.read_bytes()).get("UIBackgroundModes", []): bad.append(f"built {f.relative_to(app)}: background location")
                for k in plistlib.loads(f.read_bytes()):
                    if re.search(WORDS, k): bad.append(f"{f.relative_to(app)}: {k}")
            elif f.open("rb").read(4) in (b"\xcf\xfa\xed\xfe", b"\xca\xfe\xba\xbe"):
                for m in sorted(set(re.findall(WORDS.encode(), f.read_bytes()))): bad.append(f"built {f.relative_to(app)}: {m.decode()}")
            elif f.name == "PrivacyInfo.xcprivacy" and plistlib.loads(f.read_bytes()).get("NSPrivacyTracking"): bad.append(f"built {f.relative_to(app)}: tracks")
print("\n".join(sorted(set(bad))) or f"no tracking, no ads, nothing collected ({len(manifests)} privacy manifests), no CallKit, no background location")
sys.exit(1 if bad else 0)
