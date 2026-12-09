#!/usr/bin/env bash
# Run only on a fresh isolated CI emulator. Never use a real vehicle.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && -n "${RUNNER_TEMP:-}" ]]
adb install --no-incremental "$RUNNER_TEMP/rak-build/debug/app-debug.apk"
adb install --no-incremental "$RUNNER_TEMP/rak-build/debug/app-debug-androidTest.apk"
result="$(adb shell am instrument -w -e isolated 1 -e mode offline_visual ru.rak.ha.test/ru.rak.ha.RakApiProbe)"
printf '%s\n' "$result"
grep -q '^INSTRUMENTATION_RESULT: probe=PASS' <<< "$result"
grep -q '^INSTRUMENTATION_CODE: -1' <<< "$result"
! grep -q 'shortMsg=Process crashed' <<< "$result"
