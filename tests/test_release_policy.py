"""Offline negative and positive checks for the exact-candidate gate."""
import unittest
from release_policy import (OWNER, candidate_tag, names, manifest_name, validate_approval,
                            validate_jobs, validate_manifest, asset_map, verify_zip)
import tempfile
from pathlib import Path
import hashlib
import zipfile

V = "5.0.1"
SHA = "a" * 40
HASH = "b" * 64
PREVIOUS = {"tag": "v5.0.0", "apk_sha256": "c" * 64}

def approval():
    return {"sender": {"login": OWNER, "type": "User"},
            "inputs": {"version": V, "commit": SHA, "apk_sha256": HASH}}

def jobs():
    return [{"name": name, "status": "completed", "conclusion": "success"}
            for name in ("release-needed", "history-secrets", "safety-and-lint", "signed-upgrade (29)",
                         "signed-upgrade (35)", "android-api-v2 (API 29, Integration 2.0.0)",
                         "android-api-v2 (API 35, Integration 2.0.0)", "build")]

class PolicyTests(unittest.TestCase):
    def test_owner_approval(self):
        self.assertEqual(validate_approval(approval(), OWNER, OWNER, SHA, V), HASH)
        for actor, triggering, sha, version in (("other", OWNER, SHA, V), (OWNER, "other", SHA, V),
                                                 (OWNER, OWNER, "d"*40, V), (OWNER, OWNER, SHA, "5.0.2")):
            with self.assertRaises(RuntimeError):
                validate_approval(approval(), actor, triggering, sha, version)
        bad = approval()
        bad["sender"]["type"] = "Bot"
        with self.assertRaises(RuntimeError):
            validate_approval(bad, OWNER, OWNER, SHA, V)
        bad = approval()
        bad["inputs"]["apk_sha256"] = ""
        with self.assertRaises(RuntimeError):
            validate_approval(bad, OWNER, OWNER, SHA, V)

    def test_immutable_old_release(self):
        for version in ("5.0.0", "4.7.4", "5.0.1-rc", "05.0.1"):
            with self.assertRaises(RuntimeError):
                candidate_tag(version, SHA)

    def test_full_ci(self):
        validate_jobs(jobs())
        for i in range(len(jobs())):
            for conclusion in ("skipped", "failure", "cancelled"):
                bad = jobs()
                bad[i]["conclusion"] = conclusion
                with self.assertRaises(RuntimeError):
                    validate_jobs(bad)
            bad = jobs()
            bad.pop(i)
            with self.assertRaises(RuntimeError):
                validate_jobs(bad)
        bad = jobs()
        bad[6]["name"] = "android-api-v2 (API 35, Integration 1.0.6)"
        with self.assertRaises(RuntimeError):
            validate_jobs(bad)

    def test_manifest(self):
        hashes = {n: HASH for n in names(V)}
        manifest = {"version": V, "commit": SHA, "candidate_tag": candidate_tag(V, SHA),
                    "previous": PREVIOUS, "run_id": 1, "run_attempt": 1, "assets": hashes}
        assets = dict(hashes, **{manifest_name(V): "d"*64})
        validate_manifest(manifest, V, SHA, HASH, assets, PREVIOUS)
        for params in ((V, SHA, "d"*64, assets, PREVIOUS),
                       (V, "d"*40, HASH, assets, PREVIOUS),
                       (V, SHA, HASH, dict(assets, extra=HASH), PREVIOUS),
                       (V, SHA, HASH, dict(assets, **{names(V)[0]: "d"*64}), PREVIOUS),
                       (V, SHA, HASH, assets, {"tag": "v5.0.1", "apk_sha256": HASH})):
            with self.assertRaises(RuntimeError):
                validate_manifest(manifest, *params)
        with self.assertRaises(RuntimeError):
            asset_map({"assets": [{"name": "a", "digest": None, "size": 1, "state": "uploaded"}]})

    def test_zip_contains_exact_apk(self):
        with tempfile.TemporaryDirectory() as d:
            folder = Path(d)
            apk, archive, *_ = names(V)
            (folder / apk).write_bytes(b"synthetic APK")
            with zipfile.ZipFile(folder / archive, "w") as z:
                z.write(folder / apk, apk)
            verify_zip(folder, V)
            with zipfile.ZipFile(folder / archive, "w") as z:
                z.writestr(apk, b"wrong content")
            with self.assertRaises(RuntimeError):
                verify_zip(folder, V)

if __name__ == "__main__":
    unittest.main()
