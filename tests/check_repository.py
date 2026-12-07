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
# Normal status labels and command tiles follow the user accent; warnings remain semantic.
palette = (java / "AppPalette.java").read_text()
main = (java / "MainActivity.java").read_text()
cloud = (java / "CloudScreen.java").read_text()
widgets = (java / "VehicleWidgets.java").read_text()
assert "good=accent;" in palette and "good=l?" not in palette
assert "good=MainActivity.ACCENT" in cloud
assert "status.setTextColor(statusTone)" in cloud and "AppPalette.statusSurface(MainActivity.BG,statusTone)" in cloud
assert "int statusTone=ready&&" in cloud and "MainActivity.GOOD" not in cloud
assert "int tone=j<=3?ACCENT:TEXT;" in main and "(j==10||j==12)?WARN" not in main
assert "int tone=MainActivity.ACCENT;" in cloud and "k==3||k==0?MainActivity.WARN" not in cloud
assert "smsPermissionStatus.setTextColor(ok?ACCENT:WARN)" in main
assert "success?MainActivity.ACCENT:MainActivity.WARN" in (java / "ActionBanner.java").read_text()
assert "int success=normal;" in widgets and "colors.good" not in widgets
print("RAK repository consistency checks passed")
