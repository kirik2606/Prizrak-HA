#!/usr/bin/env bash
# Mock only the Gradle executable and sleep, never call the network.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
export PATH="$tmp:$PATH" MOCK_COUNT="$tmp/count"
cat > "$tmp/gradle" <<'MOCK'
#!/usr/bin/env bash
n=0; if [[ -f "$MOCK_COUNT" ]]; then read -r n < "$MOCK_COUNT"; fi
n=$((n+1)); echo "$n" > "$MOCK_COUNT"
case "$MOCK_CASE" in
  success) exit 0 ;;
  retry) if (( n == 1 )); then echo "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"; exit 42; fi; exit 0 ;;
  exhaust) echo "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"; exit 42 ;;
  compile) echo "A.java: error: cannot find symbol"; exit 17 ;;
  mixed) echo "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"; echo "A.java: error: cannot find symbol"; exit 17 ;;
  other) echo "Could not GET 'https://other.invalid/example.pom'. Received status code 429 from server: Too Many Requests"; exit 19 ;;
esac
MOCK
printf '#!/usr/bin/env bash\nexit 0\n' > "$tmp/sleep"
chmod +x "$tmp/gradle" "$tmp/sleep"
check() {
  export MOCK_CASE="$1"
  rm -f "$MOCK_COUNT"
  local actual=0
  bash "$root/tests/gradle_ci.sh" :app:lintRelease >/dev/null || actual=$?
  [[ "$actual" == "$2" && "$(cat "$MOCK_COUNT")" == "$3" ]]
}
check success 0 1
check retry 0 2
check exhaust 42 3
check compile 17 1
check mixed 17 1
check other 19 1
echo 'Gradle CI retry policy checks passed'
