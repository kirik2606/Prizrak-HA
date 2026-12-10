"""Actual RAK HA Android v1 client against a disposable, loopback-only HA fixture."""
import base64
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from uuid import UUID, uuid4

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec

if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RAK_ISOLATED_ANDROID") != "1":
    raise RuntimeError("Run only in the dedicated disposable CI job")
root = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(root / "research" / "foundation"))
from test_foundation import (await_startup, create_owner, start, submit, loaded,
                             selection, menu, OPTIONS, expect, ws_call)


def run(mode, **args):
    command = ["adb", "shell", "am", "instrument", "-w", "-e", "isolated", "1", "-e", "mode", mode]
    for key, value in args.items():
        command.extend(["-e", key, str(value)])
    command.append("ru.rak.ha.test/ru.rak.ha.RakApiProbe")
    response = subprocess.run(command, capture_output=True, text=True, timeout=180 if mode.startswith("dynamic_") else 100)
    fields = {}
    for line in response.stdout.splitlines():
        if line.startswith("INSTRUMENTATION_RESULT: ") and "=" in line:
            key, value = line[len("INSTRUMENTATION_RESULT: "):].split("=", 1)
            fields[key] = value
    assert response.returncode == 0 and fields.get("probe") == "PASS", (
        "Android probe failed: " + mode + " " + fields.get("probe", "no result"))
    assert "INSTRUMENTATION_CODE: -1" in response.stdout
    print("PASS: " + mode, flush=True)
    return fields


def encoded(qr):
    return base64.urlsafe_b64encode(json.dumps(qr, separators=(",", ":")).encode()).decode().rstrip("=")


def main():
    server = os.environ["RAK_SERVER_VERSION"]
    assert server in ("1.0.0", "1.0.1", "1.0.2", "1.0.3", "1.0.4", "1.0.5", "1.0.6")
    # await_startup explicitly refuses an already-onboarded HA.
    await_startup()
    admin = create_owner()["access_token"]
    assert expect("GET", "/api/config", 200, token=admin)["version"] == "2026.12.0"
    assert start(admin, "prizrak")["type"] == "create_entry"
    loaded(admin, "prizrak")
    flow = start(admin, "rak_ha")
    choices = selection(flow)
    selected = next(row for row in choices if row["label"] == "synthetic-a")
    assert len(choices) == 2
    assert submit(admin, flow, {"vehicle": selected["value"], "local_url": "http://127.0.0.1:8123",
                                "external_url": ""})["type"] == "create_entry"
    entry = loaded(admin, "rak_ha")[0]["entry_id"]
    pair = menu(admin, entry, "pair")
    permissions = ["vehicle_read", "vehicle_history", "vehicle_location", "vehicle_events", "command_start",
                   "scenario_read", "scenario_create", "scenario_delete", "scenario_control"]
    form = submit(admin, pair, {"permissions": permissions, "trusted": True}, OPTIONS) if server == "1.0.0" else pair
    qr = json.loads(next(f for f in form["data_schema"] if f["name"] == "qr")["selector"]["qr_code"]["data"])
    wrong = ec.generate_private_key(ec.SECP256R1()).public_key().public_bytes(
        serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    run("diagnostics")
    run("wrong_pin", qr=encoded({**qr, "server_public_key": base64.urlsafe_b64encode(wrong).decode().rstrip("=")}))
    run("wrong_server", qr=encoded({**qr, "server_id": str(uuid4())}))
    proof = run("pair", qr=encoded(qr))
    run("before_approval")
    assert submit(admin, form, {"code": proof["code"]}, OPTIONS)["reason"] == "pairing_complete"
    # 1.0.0 grants selected permissions at pairing; newer versions grant all initially.
    if server != "1.0.0":
        phone = submit(admin, menu(admin, entry, "phones"), {"client": proof["client_id"]}, OPTIONS)
        assert submit(admin, phone, {"permissions": permissions, "revoke": False, "confirm": True}, OPTIONS)["reason"] == "phone_saved"
    run("sensor_types")
    run("read", speed=0)
    run("sensor_contract", server=server)
    run("schema_mode", server=server)
    run("routes_prepare")
    # Simulate the local route disappearing while the WSS origin remains reachable.
    subprocess.run(["adb", "reverse", "--remove", "tcp:8123"], check=True)
    try:
        run("routes_external")
    finally:
        subprocess.run(["adb", "reverse", "tcp:8123", "tcp:8123"], check=True)
    run("routes_restore")
    # Address checks now validate both origins. Separate the remaining suite from route admission.
    time.sleep(61)
    run("presentation")
    assert ws_call(admin, type="rak_ha_foundation_lab/press_counts")["result"] == {}
    run("command")
    counts = ws_call(admin, type="rak_ha_foundation_lab/press_counts")["result"]
    assert counts == {"synthetic-a:autolaunch_on": 1}
    if server == "1.0.0":
        grant = menu(admin, entry, "native_management")
        assert submit(admin, grant, {"allow": True, "confirm": True}, OPTIONS)["reason"] == "native_management_granted"
    run("scenarios")
    # Inspect the actual disabled HA automation created from Android's stop spec.
    # User OR must be separate from the mandatory server-side AND; no autonomous
    # grant or actual trigger is issued by this disposable test.
    seed = run("native_stop_seed")
    scenario_id = seed["scenario_id"]
    assert str(UUID(scenario_id)) == scenario_id
    path = "/api/config/automation/config/rak_ha_" + scenario_id
    native = expect("GET", path, 200, token=admin)
    assert native["actions"][0]["data"]["operation"] == "stop"
    mandatory, user_conditions = native["conditions"]
    assert mandatory["condition"] == "and" and user_conditions["condition"] == "or"
    rpm, lock, guard, speed = mandatory["conditions"]
    assert rpm["condition"] == "numeric_state" and rpm["above"] == 0
    assert rpm["entity_id"] == "sensor.synthetic_a_rpm"
    assert lock["condition"] == "state" and lock["state"] == "off"
    assert lock["entity_id"] == "binary_sensor.synthetic_a_central_lock"
    assert guard["condition"] == "state" and guard["state"] == "on"
    assert guard["entity_id"] == "binary_sensor.synthetic_a_guard"
    assert speed["condition"] == "template" and "sensor.synthetic_a_speed" in speed["value_template"]
    assert "float(default=none) == 0" in speed["value_template"]
    # Modify only ordinary editable fields through the actual HA admin path.
    # Android must re-read the server's edit without maintaining its own rules.
    native["alias"] = "Synthetic HA edit"
    native["triggers"][0]["at"] = "13:45:00"
    native.pop("initial_state", None)
    expect("POST", path, 200, token=admin, body=native)
    run("native_stop_edited", scenario_id=scenario_id)
    assert ws_call(admin, type="rak_ha_foundation_lab/press_counts")["result"] == counts
    phones = menu(admin, entry, "phones")
    phone = submit(admin, phones, {"client": proof["client_id"]}, OPTIONS)
    restricted = [p for p in permissions if p not in ("vehicle_location", "vehicle_events")]
    assert submit(admin, phone, {"permissions": restricted, "revoke": False, "confirm": True}, OPTIONS)["reason"] == "phone_saved"
    run("restricted_presentation")
    assert ws_call(admin, type="rak_ha_foundation_lab/press_counts")["result"] == counts
    if server in ("1.0.4", "1.0.5", "1.0.6"):
        # The unmodified HA gateway permits only 30 connection starts per 60 seconds.
        # The legacy/full suite already consumes most of that budget. Separate the
        # additional dynamic suite by a complete admission window; no retries, no
        # server patch, no change to the client or the assertions.
        subprocess.run(["adb", "shell", "am", "force-stop", "ru.rak.ha"], check=True)
        print("Isolated dynamic suite: separate gateway admission window", flush=True)
        time.sleep(61)
        run("dynamic_restricted")
        phone = submit(admin, menu(admin, entry, "phones"), {"client": proof["client_id"]}, OPTIONS)
        full = permissions + ["command_guard_on", "command_guard_off", "command_stop"]
        assert submit(admin, phone, {"permissions": full, "revoke": False, "confirm": True}, OPTIONS)["reason"] == "phone_saved"
        run("dynamic_wire")
        run("dynamic_ui")
        assert ws_call(admin, type="rak_ha_foundation_lab/press_counts")["result"] == counts
    phones = menu(admin, entry, "phones")
    phone = submit(admin, phones, {"client": proof["client_id"]}, OPTIONS)
    assert submit(admin, phone, {"permissions": [], "revoke": True, "confirm": True}, OPTIONS)["reason"] == "phone_saved"
    run("revoked")


if __name__ == "__main__":
    main()
