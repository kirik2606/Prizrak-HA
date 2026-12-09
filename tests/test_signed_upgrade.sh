#!/usr/bin/env bash
# No network, server, car, or real credential is used by this probe.
set -euo pipefail
adb install "$RUNNER_TEMP/rak-previous.apk"
adb install "$RUNNER_TEMP/rak-probe.apk"
probe() {
  local result
  result="$(adb shell am instrument -w -e mode "$1" ru.rak.ha.test/ru.rak.ha.RakUpgradeProbe)"
  printf '%s\n' "$result"
  grep -q '^INSTRUMENTATION_RESULT: probe=PASS' <<< "$result"
}
probe seed
adb push "$RUNNER_TEMP/rak-candidate.apk" /sdcard/Android/data/ru.rak.ha/files/rak-candidate.apk
probe verify
adb install -r "$RUNNER_TEMP/rak-candidate.apk"
probe after
