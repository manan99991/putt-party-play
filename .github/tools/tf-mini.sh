#!/bin/bash
# TestFlight from the Mac mini without fastlane (25 Dec, lesson 20). Run from ios/ with ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8_B64,
# TEAM_ID, IOS_DIST_P12_B64 set. $1 = yes uploads; anything else is a dry run (build, sign, store check). The caller's
# always-run step must call tf-mini-cleanup.sh. Used by tf-mini.yml and ios.yml.
set +x +e
export DEVELOPER_DIR="$(ls -d /Applications/Xcode*.app | sort -V | tail -1)/Contents/Developer"
LOG="$GITHUB_WORKSPACE/tf.log"; : > "$LOG"; say() { echo "TF| $*" | tee -a "$LOG"; }
W="$RUNNER_TEMP/tf"; mkdir -p "$W"
security list-keychains -d user | tr -d '"' | xargs > "$W/oldkc.txt"
(umask 077; printf '%s' "$IOS_DIST_P12_B64" | base64 -d > "$W/dist.p12")
bash "$GITHUB_WORKSPACE/.github/tools/mini-preflight.sh" "$W/dist.p12" tenzyshared | tee -a "$LOG"; [ "${PIPESTATUS[0]}" = 0 ] || exit 1
# The shared distribution certificate, in a keychain of this job's own.
(umask 077; printf '%s' "$IOS_DIST_P12_B64" | base64 -d > "$W/dist.p12")
openssl pkcs12 -in "$W/dist.p12" -passin pass:tenzyshared -nokeys -clcerts -out "$W/dist.pem" 2>/dev/null || openssl pkcs12 -legacy -in "$W/dist.p12" -passin pass:tenzyshared -nokeys -clcerts -out "$W/dist.pem"
KC="$W/tf.keychain-db"; PW=$(openssl rand -hex 20); echo "::add-mask::$PW"
security create-keychain -p "$PW" "$KC"; security set-keychain-settings -lut 7200 "$KC"; security unlock-keychain -p "$PW" "$KC"
security list-keychains -d user -s "$KC" /Library/Keychains/System.keychain
security import "$W/dist.p12" -k "$KC" -f pkcs12 -P tenzyshared -T /usr/bin/codesign -T /usr/bin/security >/dev/null
curl -fsSL -o "$W/wwdr.cer" https://www.apple.com/certificateauthority/AppleWWDRCAG3.cer && security import "$W/wwdr.cer" -k "$KC" >/dev/null 2>&1
security set-key-partition-list -S apple-tool:,apple:,codesign: -s -k "$PW" "$KC" >/dev/null 2>&1
say "distribution identities: $(security find-identity -v -p codesigning "$KC" | grep -c 'Apple Distribution')"
# App Store profiles, one per target.
NAMES=$(python3 "$GITHUB_WORKSPACE/.github/tools/store-sign.py" "$W/dist.pem" "$W/profiles" com.tenzy.toolkit com.tenzy.toolkit.share com.tenzy.toolkit.widget 2> "$W/sign.log")
[ -n "$NAMES" ] || { grep "SIGN|" "$W/sign.log" | tee -a "$LOG"; exit 1; }
say "profiles made: $(echo "$NAMES" | python3 -c 'import json,sys;print(len(json.load(sys.stdin)))')"
PD="$HOME/Library/MobileDevice/Provisioning Profiles"; mkdir -p "$PD"; : > "$W/installed.txt"
for f in "$W/profiles"/*.mobileprovision; do U=$(security cms -D -i "$f" | plutil -extract UUID raw -); cp "$f" "$PD/$U.mobileprovision"; echo "$PD/$U.mobileprovision" >> "$W/installed.txt"; done
# Private Cloud Compute: copied in only when the App Store profile grants it (as the fastlane lane did).
security cms -D -i "$W/profiles/com.tenzy.toolkit.mobileprovision" > "$W/main.plist"
PCC=$(grep -oiE "<key>[^<]*(cloud-compute|private-cloud|privatecloud|foundation-models)[^<]*</key>" "$W/main.plist" | sed 's/<[^>]*>//g' | sort -u)
XC=()
if [ -n "$PCC" ]; then
  for k in $PCC; do V=$(/usr/libexec/PlistBuddy -x -c "Print :Entitlements:$k" "$W/main.plist"); python3 - "$k" "$V" <<'PY'
import plistlib,sys
p="HandyTools/HandyTools.entitlements"; d=plistlib.load(open(p,"rb")); d[sys.argv[1]]=plistlib.loads(sys.argv[2].encode()); plistlib.dump(d,open(p,"wb"))
PY
  done; XC=('SWIFT_ACTIVE_COMPILATION_CONDITIONS=$(inherited) TENZY_PCC')
fi
say "Private Cloud Compute in the profile: $([ -n "$PCC" ] && echo yes || echo no)"
# Each target signed by hand with its own App Store profile.
sed -i '' "s/YOUR_TEAM_ID/$TEAM_ID/g" project.yml HandyTools/Resources/Products.storekit
NAMES="$NAMES" python3 - <<'PY'
import json,os
n=json.loads(os.environ["NAMES"]); t=os.environ["TEAM_ID"]; p="project.yml"; s=open(p).read()
def extra(bid): return f'CODE_SIGN_STYLE: Manual, CODE_SIGN_IDENTITY: "Apple Distribution", PROVISIONING_PROFILE_SPECIFIER: "{n[bid]}", DEVELOPMENT_TEAM: {t}'
main="        PRODUCT_BUNDLE_IDENTIFIER: com.tenzy.toolkit\n"; assert s.count(main)==1
s=s.replace(main, main+"".join(f"        {kv.strip()}\n" for kv in extra("com.tenzy.toolkit").replace(", ", "\n").split("\n")))
for bid in ["com.tenzy.toolkit.share","com.tenzy.toolkit.widget"]:
    old="{ PRODUCT_BUNDLE_IDENTIFIER: %s }" % bid; assert s.count(old)==1, bid
    s=s.replace(old, "{ PRODUCT_BUNDLE_IDENTIFIER: %s, %s }" % (bid, extra(bid)))
open(p,"w").write(s)
PY
bash "$GITHUB_WORKSPACE/.github/tools/xcodegen.sh" generate >/dev/null
BN=$(date +%s)
for p in HandyTools ShareExtension StickyWidget; do /usr/libexec/PlistBuddy -c "Set :CFBundleVersion $BN" "$p/Info.plist" 2>/dev/null || /usr/libexec/PlistBuddy -c "Add :CFBundleVersion string $BN" "$p/Info.plist"; done
say "version $(grep -m1 MARKETING_VERSION project.yml | tr -dc '0-9.') build $BN"
AR="$W/Tenzy.xcarchive"
xcodebuild archive -project HandyTools.xcodeproj -scheme HandyTools -configuration Release -destination generic/platform=iOS -archivePath "$AR" OTHER_CODE_SIGN_FLAGS="--keychain $KC" "${XC[@]}" > "$W/archive.log" 2>&1
A=$?; say "archive exit $A"; [ $A = 0 ] || { grep -aE "error:" "$W/archive.log" | sed -E 's/"[^"]*"/"(name)"/g; s#/Users/[^ ]*#(path)#g' | sort -u | head -15 | tee -a "$LOG"; exit 1; }
NAMES="$NAMES" TEAM_ID="$TEAM_ID" python3 - "$W/export.plist" export <<'PY'
import json,os,plistlib,sys
plistlib.dump({"method":"app-store-connect","teamID":os.environ["TEAM_ID"],"signingStyle":"manual","signingCertificate":"Apple Distribution",
               "provisioningProfiles":json.loads(os.environ["NAMES"]),"destination":sys.argv[2],"uploadSymbols":True},open(sys.argv[1],"wb"))
PY
xcodebuild -exportArchive -archivePath "$AR" -exportOptionsPlist "$W/export.plist" -exportPath "$W/ipa" > "$W/export.log" 2>&1
E=$?; say "export exit $E"; [ $E = 0 ] || { grep -aE "error:" "$W/export.log" | sed -E 's/"[^"]*"/"(name)"/g' | head -10 | tee -a "$LOG"; exit 1; }
IPA=$(ls "$W/ipa"/*.ipa | head -1); mkdir -p "$W/checked"; (cd "$W/checked" && unzip -q "$IPA")
bash "$GITHUB_WORKSPACE/.github/tools/built-app.sh" "$W/checked" > "$W/check.log" 2>&1; C=$?
grep -E "background modes|program files|CallKit linked [1-9]|tracking|no-tracking|FAIL" "$W/check.log" | head -12 | sed 's/^/TF| /' | tee -a "$LOG"
say "store build check exit $C"; [ $C = 0 ] || { say "not uploaded"; exit 1; }
if [ "${1:-no}" = "yes" ]; then
  KP="$W/AuthKey.p8"; (umask 077; printf '%s' "$ASC_KEY_P8_B64" | base64 -d > "$KP")
  NAMES="$NAMES" TEAM_ID="$TEAM_ID" python3 - "$W/upload.plist" upload <<'PY'
import json,os,plistlib,sys
plistlib.dump({"method":"app-store-connect","teamID":os.environ["TEAM_ID"],"signingStyle":"manual","signingCertificate":"Apple Distribution",
               "provisioningProfiles":json.loads(os.environ["NAMES"]),"destination":sys.argv[2],"uploadSymbols":True},open(sys.argv[1],"wb"))
PY
  xcodebuild -exportArchive -archivePath "$AR" -exportOptionsPlist "$W/upload.plist" -exportPath "$W/up" -authenticationKeyPath "$KP" -authenticationKeyID "$ASC_KEY_ID" -authenticationKeyIssuerID "$ASC_ISSUER_ID" > "$W/upload.log" 2>&1
  U=$?; grep -aE "error:|Upload|EXPORT (SUCCEEDED|FAILED)" "$W/upload.log" | sed -E 's/"[^"]*"/"(name)"/g' | tail -8 | sed 's/^/TF| /' | tee -a "$LOG"
  say "upload exit $U"; [ $U = 0 ] && say "UPLOADED $(grep -m1 MARKETING_VERSION project.yml | tr -dc "0-9.") build $BN" || exit 1
else
  say "dry run: built, signed, checked; not uploaded"
fi
