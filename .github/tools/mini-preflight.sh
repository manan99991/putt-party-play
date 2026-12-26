#!/bin/bash
# Before any release job on the Mac mini (lesson 20): everything the job will need, checked without changing anything.
# Usage: mini-preflight.sh <dist.p12> <p12 password>   Prints PRE| lines; exit 1 on anything missing.
set +e
bad=0; say() { echo "PRE| $*"; }
X=$(ls -d /Applications/Xcode*.app 2>/dev/null | sort -V | tail -1); [ -n "$X" ] && say "Xcode: $(basename "$X")" || { say "no Xcode"; bad=1; }
if command -v xcodegen >/dev/null || [ -x "$HOME/.local/xcodegen/bin/xcodegen" ]; then say "xcodegen: found"; else say "xcodegen: missing (xcodegen.sh will fetch it)"; fi
type -t xcodegen >/dev/null && head -c 200 "$(command -v xcodegen)" 2>/dev/null | grep -q "xcodegen.sh" && { say "xcodegen on PATH is a wrapper around xcodegen.sh: it would call itself"; bad=1; }
R=$(ruby -e 'print RUBY_VERSION' 2>/dev/null); say "ruby: ${R:-none}$(command -v fastlane >/dev/null && echo ', fastlane installed' || echo ', no fastlane (the mini path does not use it)')"
if [ -n "$1" ] && [ -f "$1" ]; then
  C=$(openssl pkcs12 -in "$1" -passin "pass:$2" -nokeys -clcerts 2>/dev/null || openssl pkcs12 -legacy -in "$1" -passin "pass:$2" -nokeys -clcerts 2>/dev/null)
  if echo "$C" | grep -q "Apple Distribution"; then
    END=$(echo "$C" | openssl x509 -noout -enddate 2>/dev/null | cut -d= -f2); say "P12: Apple Distribution certificate, valid until $END"
    echo "$C" | openssl x509 -noout -checkend 604800 >/dev/null || { say "P12 certificate expires within a week"; bad=1; }
  else say "P12: no Apple Distribution certificate inside"; bad=1; fi
else say "P12: not given"; bad=1; fi
for v in ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_P8_B64 TEAM_ID; do [ -n "${!v}" ] || { say "$v missing"; bad=1; }; done
FREE=$(df -g "$HOME" | awk 'NR==2{print $4}'); say "free space: ${FREE} GB"; [ "${FREE:-0}" -ge 8 ] || { say "under 8 GB free"; bad=1; }
curl -fsI -m 10 https://api.appstoreconnect.apple.com >/dev/null 2>&1 || curl -sI -m 10 https://api.appstoreconnect.apple.com | grep -q HTTP && say "App Store Connect reachable" || { say "App Store Connect not reachable"; bad=1; }
[ $bad = 0 ] && say "ready" || { say "NOT READY"; exit 1; }
