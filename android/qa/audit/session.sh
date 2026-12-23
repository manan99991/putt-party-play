#!/bin/bash
# One audit session: boots Android 15 (1080x2400, three buttons), installs the app with nothing granted, then runs each
# script committed as android/qa/audit/q/<session>-NN.py, in order, publishing its screenshots and log to ci-logs.
export ANDROID_HOME="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
API=${API:-35}
(sudo apt-get update -qq; sudo apt-get install -y -qq espeak-ng ffmpeg fonts-dejavu fonts-noto-color-emoji >/dev/null; pip install -q uiautomator2 pillow numpy scikit-image reportlab pypdf openpyxl qrcode) > setup.log 2>&1 &
yes | sdkmanager "system-images;android-$API;google_apis;x86_64" >/dev/null 2>&1 && echo image ok
echo no | avdmanager create avd --force --name dev --package "system-images;android-$API;google_apis;x86_64" --device pixel_6 | tail -1
sed -i 's/^hw.ramSize.*/hw.ramSize=4096/; s/^disk.dataPartition.size.*/disk.dataPartition.size=8G/' "$ANDROID_AVD_HOME/dev.avd/config.ini"
nohup emulator -avd dev -no-window -no-audio -camera-back virtualscene -camera-front emulated -no-boot-anim -gpu swiftshader_indirect -no-snapshot -memory 4096 -cores 4 > emulator.log 2>&1 &
timeout 240 adb wait-for-device
for i in $(seq 1 80); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && { echo booted; break; }; sleep 4; done
sleep 15; wait %1 2>/dev/null; tail -5 setup.log
adb shell settings put global hide_error_dialogs 0
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 0; done
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton
adb install -r audit-apk/app-debug.apk
mkdir -p fx && python3 android/qa/audit/fixtures.py fx && python3 android/qa/audit/push.py fx
BR=$GITHUB_REF_NAME; n=1; end=$(( $(date +%s) + 17000 )); idle=$(date +%s)
while [ "$(date +%s)" -lt $end ]; do
  f=$(printf 'android/qa/audit/q/%s-%02d.py' "$SESSION" $n)
  if [ ! -f "$f" ]; then
    [ $(( $(date +%s) - idle )) -gt 3600 ] && { echo "nothing to do for an hour"; break; }
    sleep 5; h=$(git ls-remote origin "refs/heads/$BR" | cut -f1)
    if [ "$h" != "$(cat .seen 2>/dev/null)" ]; then git fetch -q --depth 1 origin "$BR" && git checkout -q FETCH_HEAD -- android/qa/audit && echo "$h" > .seen; fi
    continue
  fi
  grep -q '^# STOP' "$f" && break
  o=out/$n; rm -rf "$o"; mkdir -p "$o"; echo "== $f"
  OUT=$o PYTHONPATH=android/qa/audit timeout 1500 python3 "$f" > "$o/log.txt" 2>&1; echo "exit $?" >> "$o/log.txt"
  python3 android/qa/audit/sheet.py "$o" >> "$o/log.txt" 2>&1
  bash .github/publish-log.sh "audit-b/$SESSION-$(printf %02d $n)" "$o" || echo "publish failed"
  n=$((n+1)); idle=$(date +%s)
done
