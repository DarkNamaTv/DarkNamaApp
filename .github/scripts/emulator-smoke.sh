#!/usr/bin/env bash
set -Eeuo pipefail

echo "Downloaded APK files:"
find ci-apks -type f -name '*.apk' -print

APP_APK="$(find ci-apks/full/debug -type f -name '*.apk' ! -iname '*androidtest*' -print -quit)"
TEST_APK="$(find ci-apks/androidTest/full/debug -type f -name '*.apk' -print -quit)"
if [[ -z "$APP_APK" || -z "$TEST_APK" ]]; then
  echo "Required APK missing: app=$APP_APK test=$TEST_APK"
  exit 1
fi

echo "App APK: $APP_APK"
echo "Test APK: $TEST_APK"
adb install -r "$APP_APK"
adb install -r "$TEST_APK"

set +e
TEST_OUTPUT="$(adb shell am instrument -w -r com.magickamy.liquid.test/androidx.test.runner.AndroidJUnitRunner 2>&1)"
TEST_STATUS=$?
set -e

printf '%s\n' "$TEST_OUTPUT"
if [[ $TEST_STATUS -ne 0 ]] || ! grep -Eq 'OK \([0-9]+ tests?\)' <<<"$TEST_OUTPUT"; then
  echo "INSTRUMENTATION_TESTS=FAIL (exit=$TEST_STATUS)"
  echo "Recent application and test logs:"
  adb logcat -d -t 2500 -v time | grep -E 'AndroidRuntime|FATAL EXCEPTION|Instrumentation|TestRunner|AssertionError|Exception' | tail -n 160 || true
  exit 1
fi

echo "INSTRUMENTATION_TESTS=PASS"
adb shell am force-stop com.magickamy.liquid
adb shell monkey -p com.magickamy.liquid 1
for attempt in $(seq 1 15); do
  if adb shell pidof com.magickamy.liquid >/dev/null 2>&1; then
    echo "APP_LAUNCH_SMOKE_TEST=PASS"
    exit 0
  fi
  sleep 1
done

echo "APP_LAUNCH_SMOKE_TEST=FAIL"
adb logcat -d -t 2000
exit 1
