#!/usr/bin/env bash
set -Eeuo pipefail

echo "Downloaded APK files:"
find ci-apks -type f -name '*.apk' -print

APP_APK="$(find ci-apks/app -type f -name '*.apk' ! -iname '*androidtest*' -print -quit)"
TEST_APK="$(find ci-apks/test -type f -name '*.apk' -print -quit)"
if [[ -z "$APP_APK" || -z "$TEST_APK" ]]; then
  echo "Required APK missing: app=$APP_APK test=$TEST_APK"
  exit 1
fi

echo "App APK: $APP_APK"
echo "Test APK: $TEST_APK"
adb install -r "$APP_APK"
adb install -r "$TEST_APK"

TEST_OUTPUT="$(adb shell am instrument -w -r com.dark.darknama.test/androidx.test.runner.AndroidJUnitRunner 2>&1)"
printf '%s\n' "$TEST_OUTPUT"
if ! grep -Eq 'OK \([0-9]+ tests?\)' <<<"$TEST_OUTPUT"; then
  echo "Instrumentation tests did not report success."
  exit 1
fi

adb shell am force-stop com.dark.darknama
adb shell monkey -p com.dark.darknama 1
for attempt in $(seq 1 15); do
  if adb shell pidof com.dark.darknama >/dev/null 2>&1; then
    echo "APP_LAUNCH_SMOKE_TEST=PASS"
    exit 0
  fi
  sleep 1
done

echo "APP_LAUNCH_SMOKE_TEST=FAIL"
adb logcat -d -t 2000
exit 1
