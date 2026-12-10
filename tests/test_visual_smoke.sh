#!/usr/bin/env bash
# Run only on a fresh isolated CI emulator. Never use a real vehicle.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && -n "${RUNNER_TEMP:-}" ]]
adb install --no-incremental "$RUNNER_TEMP/rak-build/debug/app-debug.apk"
adb install --no-incremental "$RUNNER_TEMP/rak-build/debug/app-debug-androidTest.apk"
font="$(adb shell settings get system font_scale | tr -d '\r')"
cleanup() {
  adb shell wm size reset >/dev/null
  adb shell wm density reset >/dev/null
  if [[ "$font" == null ]]; then adb shell settings delete system font_scale >/dev/null; else adb shell settings put system font_scale "$font" >/dev/null; fi
}
trap cleanup EXIT
probe() {
  adb shell am force-stop ru.rak.ha
  result="$(adb shell am instrument -w -e isolated 1 -e mode offline_visual ru.rak.ha.test/ru.rak.ha.RakApiProbe)"
  printf '%s\n' "$result"
  grep -q '^INSTRUMENTATION_RESULT: probe=PASS' <<< "$result"
  grep -q '^INSTRUMENTATION_CODE: -1' <<< "$result"
  ! grep -q 'shortMsg=Process crashed' <<< "$result"
}
probe
adb shell wm size 720x1280
adb shell wm density 320
adb shell settings put system font_scale 1.30
probe
adb shell wm size 1600x1000
adb shell wm density 240
probe
