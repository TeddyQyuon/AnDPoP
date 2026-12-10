#!/usr/bin/env bash
# Audit smoke test: build the minified (R8) release APK for one flavor, sign it with a
# throwaway debug key, install it on the running emulator, launch it and check for a crash.
set -euo pipefail
FLAVOR="${1:-play}"
CAP="$(tr '[:lower:]' '[:upper:]' <<< "${FLAVOR:0:1}")${FLAVOR:1}"
bash ./gradlew ":app:assemble${CAP}Release" --max-workers=2
APK="$(ls app/build/outputs/apk/"$FLAVOR"/release/*.apk | head -n 1)"
BT="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n 1)"
echo "Release APK: $APK ($(stat -c %s "$APK") bytes)"
if "$BT/zipalign" -c -P 16 4 "$APK"; then echo "RELEASE SMOKE: zipalign 16 KB check passed"; else echo "RELEASE SMOKE: zipalign 16 KB check FAILED"; fi
KS="$HOME/.android/debug.keystore"
if [ ! -f "$KS" ]; then
  mkdir -p "$HOME/.android"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out /tmp/release-signed.apk "$APK"
adb uninstall app.andpop.android >/dev/null 2>&1 || true
adb install -r /tmp/release-signed.apk
adb logcat -c
adb shell am start -W -n app.andpop.android/me.kavishdevar.librepods.MainActivity
sleep 12
adb logcat -d -b crash > /tmp/crash.txt || true
if adb shell pidof app.andpop.android >/dev/null; then echo "RELEASE SMOKE: app still running after 12 s"; else echo "RELEASE SMOKE: app is NOT running after 12 s"; fi
adb uninstall app.andpop.android >/dev/null 2>&1 || true
if grep -q "FATAL EXCEPTION" /tmp/crash.txt; then
  cat /tmp/crash.txt
  echo "RELEASE SMOKE: FAILED (crash)"
  exit 1
fi
echo "RELEASE SMOKE: PASSED (no crash)"
