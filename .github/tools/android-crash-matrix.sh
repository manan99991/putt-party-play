#!/bin/bash
# Every file kind, good and broken, through every Android engine door, on an emulator (CrashMatrixOnDeviceTest).
# Fails on any crash, throw or hang, so a crash on any format blocks the build. Run from the repo root after
# `gradle assembleDebug assembleDebugAndroidTest` in android/. Used by android.yml and android-crash-matrix.yml.
set -o pipefail
export ANDROID_HOME="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
yes | sdkmanager "system-images;android-30;google_apis;x86_64" >/dev/null 2>&1 && echo "image ok"
echo no | avdmanager --verbose create avd --force --name crash --package "system-images;android-30;google_apis;x86_64" --device pixel_6 2>&1 | tail -1
nohup emulator -avd crash -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot > emulator.log 2>&1 &
timeout 180 adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && { echo booted; break; }; sleep 5; done
adb shell settings put global hide_error_dialogs 1 || true
sleep 20
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c || true
adb shell am instrument -w -r -e class com.handytools.app.CrashMatrixOnDeviceTest com.tenzy.toolkit.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee crash-matrix.log
{ echo "== crash matrix"; grep -E "INSTRUMENTATION_STATUS: test=|INSTRUMENTATION_STATUS: stack=|INSTRUMENTATION_STATUS_CODE|Process crashed|^OK \(|FAILURES|Tests run" crash-matrix.log | head -120
  echo "== doors"; adb logcat -d -v brief 2>/dev/null | grep -c "crash-matrix .*: ok" 
  echo "== app crashes"; adb logcat -d -v brief '*:E' 2>/dev/null | grep -E "AndroidRuntime|FATAL|Fatal signal" | head -40; } | tee crash-matrix-summary.log
adb emu kill >/dev/null 2>&1 || true
grep -q "^OK (" crash-matrix.log
