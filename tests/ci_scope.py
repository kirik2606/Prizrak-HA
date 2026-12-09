"""Conservative CI routing. Unknown, malformed, or unverifiable changes require full tests."""
import json
import os
import re
import subprocess
from pathlib import Path

DOCS = frozenset({"README.md", "CHANGELOG.md"})
VISUAL = frozenset("app/src/main/res/drawable/" + name + ".xml" for name in (
    "ic_brand_accent", "ic_brand_background", "ic_brand_fill", "ic_brand_glass",
    "ic_brand_text", "ic_splash_symbol", "ic_service", "ic_automation", "ic_map_pin",
    "ic_chevron_down", "ic_chevron_up", "ic_list", "ic_nav_car",
    "ic_nav_inbox", "ic_nav_settings", "ic_nav_sms",
))


def classify(diff):
    """Parse git diff --name-status --no-renames -z. Only modified allowlisted files qualify."""
    if not diff or not diff.endswith(b"\0"):
        return "full"
    entries = diff[:-1].split(b"\0")
    if len(entries) % 2:
        return "full"
    paths = set()
    for status, raw in zip(entries[::2], entries[1::2]):
        if status != b"M":
            return "full"
        try:
            path = raw.decode("utf-8", "strict")
        except UnicodeError:
            return "full"
        if path not in DOCS and path not in VISUAL:
            return "full"
        paths.add(path)
    return "visual" if paths & VISUAL else "docs"


def scope(event_name, event, publish, upgrade, sha):
    if publish or upgrade or event_name not in {"pull_request", "push"}:
        return "full"
    try:
        base = event["pull_request"]["base"]["sha"] if event_name == "pull_request" else event["before"]
        if not all(isinstance(s, str) and re.fullmatch(r"[0-9a-f]{40}", s) and s != "0"*40 for s in (base, sha)):
            return "full"
        if subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() != sha:
            return "full"
        subprocess.run(["git", "merge-base", "--is-ancestor", base, sha], check=True)
        return classify(subprocess.check_output(["git", "diff", "--no-renames", "--name-status", "-z", base, sha, "--"]))
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError):
        return "full"


def main():
    publish = os.environ.get("RAK_PUBLISH") == "true"
    upgrade = publish or os.environ.get("RAK_UPGRADE_PR") == "true"
    try:
        event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        selected = scope(os.environ.get("GITHUB_EVENT_NAME"), event, publish, upgrade, os.environ.get("GITHUB_SHA"))
    except (OSError, KeyError, ValueError, TypeError):
        selected = "full"
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
        out.write(f"scope={selected}\nupgrade={str(upgrade).lower()}\n")
    print(f"CI scope: {selected}; signed-upgrade: {upgrade}")


if __name__ == "__main__":
    main()
