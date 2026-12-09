#!/usr/bin/env bash
# Retry the build only on a transient dependency download rate limit from Maven Central.
# Never retry Android tests, signature checks or publication; preserve the Gradle exit status.
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  : > "$log"
  set +e
  gradle --no-daemon "$@" 2>&1 | tee "$log"
  statuses=("${PIPESTATUS[@]}")
  set -e
  status="${statuses[0]}"
  if (( statuses[1] != 0 )); then exit "${statuses[1]}"; fi
  if (( status == 0 )); then exit 0; fi
  if (( attempt == 3 )) || ! grep -Eq "Could not (GET|HEAD) 'https://repo\.maven\.apache\.org/[^']+'.* (status code 429|Too Many Requests)" "$log"; then
    exit "$status"
  fi
  # A compiler/Lint/test failure must never be treated as a download problem.
  if grep -Eq '(^|[[:space:]])error:|Lint found [1-9][0-9]* errors|There were failing tests|Task .+ FAILED' "$log"; then
    exit "$status"
  fi
  delay=$((attempt * 30))
  printf 'Maven Central HTTP 429 during dependency resolution; retrying the same Gradle tasks (%s/3).\n' "$((attempt+1))"
  sleep "$delay"
done
exit 1
