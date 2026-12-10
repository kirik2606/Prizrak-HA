#!/usr/bin/env bash
# GitHub runner's old avdmanager misparses android-37.0 as android-0.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
api="$1"
target="$2"
sdk="${ANDROID_HOME:?}"
retry() {
  local attempt
  for attempt in 1 2 3; do
    if "$@"; then return 0; fi
    echo "SDK installation attempt $attempt failed" >&2
    sleep $((attempt * 5))
  done
  return 1
}
pin="$sdk/cmdline-tools/22.0"
if [[ ! -x "$pin/bin/avdmanager" ]]; then
  retry "$sdk/cmdline-tools/latest/bin/sdkmanager" --install 'cmdline-tools;22.0'
fi
[[ -x "$pin/bin/avdmanager" ]]
# The emulator action explicitly prepends cmdline-tools/latest/bin.
# Replace only the disposable runner's latest entry, not the SDK in the repository.
latest="$sdk/cmdline-tools/latest"
if [[ "$(readlink -f "$latest")" != "$(readlink -f "$pin")" ]]; then
  mv "$latest" "$sdk/cmdline-tools/rak-original-$$"
  ln -s "$pin" "$latest"
fi
"$latest/bin/sdkmanager" --version | grep -Eq '^22\.0([.]0)?[[:space:]]*$'
pkg="system-images;android-$api;$target;x86_64"
image="$sdk/system-images/android-$api/$target/x86_64"
install_image() {
  "$latest/bin/sdkmanager" --install "$pkg" && [[ -s "$image/system.img" && -s "$image/package.xml" ]]
}
retry install_image
df -h "$sdk" "$HOME"
