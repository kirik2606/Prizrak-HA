#!/usr/bin/env python3
"""Offline repository consistency checks; never contacts a vehicle or external service."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
app = root / "app"
java = app / "src/main/java/ru/rak/ha"
assets = app / "src/main/assets"
for name in ("DISCLAIMER.md", "PRIVACY.md", "SECURITY.md"):
    assert (root / name).read_bytes() == (assets / name).read_bytes(), name
notices = (assets / "THIRD_PARTY_NOTICES.md").read_text()
assert (root / "LICENSE").read_text().strip() in notices
assert (root / "THIRD_PARTY_NOTICES.md").read_text().split("MIT License", 1)[1].strip() in notices
gradle = (app / "build.gradle").read_text()
version = re.search(r"versionName '([^']+)'", gradle).group(1)
workflow = (root / ".github/workflows/build.yml").read_text()
assert "v" + version + " " in workflow
assert "RAK-HA-v" + version + ".apk" in workflow
assert "applicationId 'ru.rak.ha'" in gradle
assert "--ks-key-alias prizrak" in workflow and "PRIZRAK_SIGNING" in workflow
for f in (root / ".github/workflows").glob("*.yml"):
    for ref in re.findall(r"uses:\s*[^\s@]+@([^\s#]+)", f.read_text()):
        assert re.fullmatch(r"[a-f0-9]{40}", ref), (f.name, ref)
online = (java / "OnlineSettings.java").read_text()
assert "confirmTecel(a,()->switchSourceNow(a,true))" in online
assert "confirmTecel(a,()->tecel(a))" in online
assert "https://tecel.ru/terms.html" in online and "https://tecel.ru/privacy.html" in online
assert 'SmsAddress.selection(aliases.length),aliases,"date DESC"' in (java / "MainActivity.java").read_text()
assert "VehicleSafety.observe" in (java / "CloudScreen.java").read_text()
assert "VehicleSafety.observe" in (java / "WidgetTecel.java").read_text()
assert "VehicleSafety.guard(value)" in (java / "TecelModel.java").read_text()
print("RAK repository consistency checks passed")
