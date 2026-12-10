"""Fail-closed RAK HA candidate publication and owner-only exact APK promotion."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

REPO = "kirik2606/RAK-HA"
OWNER = "kirik2606"
CERT = "0dc7a026cbf77b4f229e4c8c3eb811d2df7fc4e97e7e809f413b1baf6186d3ef"
SHA = re.compile(r"[0-9a-f]{40}")
DIGEST = re.compile(r"[0-9a-f]{64}")
VERSION = re.compile(r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")

def require(ok, message):
    if not ok:
        raise RuntimeError(message)

def version_tuple(version):
    require(isinstance(version, str) and VERSION.fullmatch(version), "Invalid release version")
    return tuple(map(int, version.split(".")))

def new_version(version):
    require(version_tuple(version) > (5, 0, 0), "5.0.0 and older releases are immutable")
    return version

def candidate_tag(version, commit):
    new_version(version)
    require(isinstance(commit, str) and SHA.fullmatch(commit), "Invalid commit")
    return f"v{version}-rc-{commit}"

def names(version):
    prefix = f"RAK-HA-v{version}"
    return [prefix + suffix for suffix in (".apk", ".zip", "-licenses.md", "-sbom.json")]

def manifest_name(version):
    return f"RAK-HA-v{version}-candidate.json"

def sha256(path):
    with Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def gh(*args):
    return subprocess.check_output(["gh", *args], text=True)

def api(path):
    return json.loads(gh("api", f"repos/{REPO}/{path}"))

def main_sha():
    return api("branches/main")["commit"]["sha"]

def current_version():
    text = Path("app/build.gradle").read_text()
    versions = re.findall(r"versionName '([^']+)'", text)
    require(len(versions) == 1, "Ambiguous Gradle version")
    return versions[0]

def context():
    require(os.environ.get("GITHUB_REPOSITORY") == REPO and os.environ.get("GITHUB_REF") == "refs/heads/main", "Wrong repository or branch")
    commit = os.environ.get("GITHUB_SHA")
    require(isinstance(commit, str) and SHA.fullmatch(commit) and main_sha() == commit, "main has changed")
    return commit

def validate_approval(event, actor, triggering_actor, commit, version):
    require(actor == OWNER and triggering_actor == OWNER and event.get("sender", {}).get("login") == OWNER and event.get("sender", {}).get("type") == "User", "Owner approval required")
    inputs = event.get("inputs", {})
    require(inputs.get("version") == version and inputs.get("commit") == commit, "Approval is for a different version or commit")
    digest = inputs.get("apk_sha256")
    require(isinstance(digest, str) and DIGEST.fullmatch(digest), "Invalid approved APK SHA-256")
    return digest

def asset_map(release):
    assets = release.get("assets", [])
    result = {}
    for asset in assets:
        name, digest = asset.get("name"), asset.get("digest")
        require(isinstance(name, str) and name not in result, "Invalid or duplicate release asset")
        require(isinstance(digest, str) and digest.startswith("sha256:") and DIGEST.fullmatch(digest[7:]), "Missing asset digest")
        require(asset.get("state") == "uploaded" and type(asset.get("size")) is int and asset["size"] > 0, "Invalid release asset")
        result[name] = digest[7:]
    return result

def latest_previous(version):
    rel = api("releases/latest")
    tag = rel.get("tag_name", "")
    require(not rel.get("draft") and not rel.get("prerelease") and tag.startswith("v"), "Previous stable release missing")
    previous = tag[1:]
    require(version_tuple(previous) < version_tuple(version), "Version must increase")
    digest = asset_map(rel).get(f"RAK-HA-v{previous}.apk")
    require(digest is not None, "Previous official APK missing")
    return {"tag": tag, "apk_sha256": digest}

def ensure_absent(tag):
    # Fail on API errors; do not treat an unavailable network as absence.
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    require(not any(r.get("tag_name") == tag for page in pages for r in page), "Release already exists")
    tag_pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/tags?per_page=100"))
    require(not any(r.get("name") == tag for page in tag_pages for r in page), "Tag already exists")

def verify_certificate(apk):
    verifier = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/apksigner"
    result = subprocess.check_output([str(verifier), "verify", "--verbose", "--print-certs", str(apk)], text=True)
    digests = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)", result)
    require([d.lower() for d in digests] == [CERT], "Unexpected APK signing certificate")

def verify_zip(folder, version):
    apk, archive, *_ = names(version)
    with zipfile.ZipFile(folder / archive) as z:
        require(z.namelist() == [apk] and z.getinfo(apk).file_size == (folder / apk).stat().st_size, "ZIP must contain exactly the tested APK")
        with z.open(apk) as stream:
            require(hashlib.file_digest(stream, "sha256").hexdigest() == sha256(folder / apk), "ZIP APK differs")

def validate_jobs(jobs):
    successful = {j["name"] for j in jobs if j.get("status") == "completed" and j.get("conclusion") == "success"}
    require({"release-needed", "history-secrets", "safety-and-lint", "signed-upgrade (29)", "signed-upgrade (35)", "build"} <= successful, "Required candidate jobs not successful")
    integration = [j for j in jobs if j["name"].startswith("android-api-v2 (")]
    matches = [re.fullmatch(r"android-api-v2 \(API (29|35), Integration ([0-9]+\.[0-9]+\.[0-9]+)\)", j["name"]) for j in integration]
    require(len(matches) == 2 and all(matches) and {m[1] for m in matches} == {"29", "35"} and len({m[2] for m in matches}) == 1, "Unexpected integration matrix")
    require(all(j["name"] in successful for j in integration), "Integration tests failed")

def validate_manifest(manifest, version, commit, approved, assets, previous):
    require(manifest.get("version") == version and manifest.get("commit") == commit and manifest.get("candidate_tag") == candidate_tag(version, commit), "Candidate identity mismatch")
    require(manifest.get("previous") == previous, "Previous stable changed")
    require(type(manifest.get("run_id")) is int and manifest["run_id"] > 0 and type(manifest.get("run_attempt")) is int and manifest["run_attempt"] > 0, "Invalid CI identity")
    hashes = manifest.get("assets")
    require(isinstance(hashes, dict) and set(hashes) == set(names(version)), "Incomplete candidate manifest")
    require(set(assets) == set(hashes) | {manifest_name(version)}, "Unexpected release asset set")
    require(all(assets[name] == value for name, value in hashes.items()), "Published assets differ from manifest")
    require(hashes[names(version)[0]] == approved, "APK SHA-256 differs from owner approval")

def publish_candidate(version, previous_apk):
    new_version(version)
    commit = context()
    require(version == current_version(), "Workflow version differs from Gradle")
    require(os.environ.get("GITHUB_EVENT_NAME") in ("push", "workflow_dispatch"), "Invalid candidate event")
    previous = latest_previous(version)
    require(sha256(previous_apk) == previous["apk_sha256"], "Upgrade must test the actual latest official APK")
    tag = candidate_tag(version, commit)
    ensure_absent("v" + version)
    ensure_absent(tag)
    folder = Path.cwd()
    apk, archive, licenses, sbom = names(version)
    verify_certificate(folder / apk)
    with zipfile.ZipFile(folder / archive, "x", compression=zipfile.ZIP_DEFLATED) as z:
        z.write(folder / apk, apk)
    verify_zip(folder, version)
    hashes = {name: sha256(folder / name) for name in names(version)}
    manifest = {"version": version, "commit": commit, "candidate_tag": tag,
                "run_id": int(os.environ["GITHUB_RUN_ID"]), "run_attempt": int(os.environ["GITHUB_RUN_ATTEMPT"]),
                "previous": previous, "assets": hashes}
    Path(manifest_name(version)).write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
    require(main_sha() == commit, "main changed before candidate publication")
    subprocess.run(["gh", "release", "create", tag, *names(version), manifest_name(version),
                    "--repo", REPO, "--target", commit, "--prerelease", "--latest=false",
                    "--title", f"RAK HA {version} — manual test candidate",
                    "--notes", f"Owner manual test required. Commit: {commit}\nAPK SHA-256: {hashes[apk]}\nCI run: {manifest['run_id']}"],
                   check=True)

def promote():
    commit = context()
    require(os.environ.get("GITHUB_EVENT_NAME") == "workflow_dispatch", "Manual approval required")
    version = new_version(current_version())
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    approved = validate_approval(event, os.environ.get("GITHUB_ACTOR"), os.environ.get("RAK_TRIGGERING_ACTOR"), commit, version)
    tag = candidate_tag(version, commit)
    stable = "v" + version
    ensure_absent(stable)
    release = api(f"releases/tags/{tag}")
    require(release.get("tag_name") == tag and release.get("prerelease") is True and release.get("draft") is False, "Published pre-release required")
    ref = api(f"git/ref/tags/{tag}")["object"]
    require(ref.get("type") == "commit" and ref.get("sha") == commit, "Candidate tag moved")
    assets = asset_map(release)
    require(set(assets) == set(names(version)) | {manifest_name(version)}, "Candidate assets missing or unexpected")
    previous = latest_previous(version)
    with tempfile.TemporaryDirectory() as directory:
        folder = Path(directory)
        subprocess.run(["gh", "release", "download", tag, "--repo", REPO, "--dir", directory], check=True)
        require({p.name for p in folder.iterdir()} == set(assets), "Downloaded asset set differs")
        for name, digest in assets.items():
            require(sha256(folder / name) == digest, "Downloaded asset digest mismatch")
        manifest = json.loads((folder / manifest_name(version)).read_text())
        validate_manifest(manifest, version, commit, approved, assets, previous)
        run_id, attempt = manifest["run_id"], manifest["run_attempt"]
        run = api(f"actions/runs/{run_id}")
        require(run.get("path") == ".github/workflows/build.yml" and run.get("head_branch") == "main" and run.get("head_sha") == commit and run.get("event") in ("push", "workflow_dispatch") and run.get("run_attempt") == attempt and run.get("status") == "completed" and run.get("conclusion") == "success", "Candidate CI not successfully completed at exact commit")
        result = api(f"actions/runs/{run_id}/attempts/{attempt}/jobs?per_page=100")
        require(result.get("total_count") == len(result["jobs"]), "Incomplete CI jobs")
        validate_jobs(result["jobs"])
        verify_certificate(folder / names(version)[0])
        verify_zip(folder, version)
        require(main_sha() == commit and latest_previous(version) == previous, "main or previous stable changed before promotion")
        require(asset_map(api(f"releases/tags/{tag}")) == assets, "Candidate assets changed before promotion")
        ensure_absent(stable)
        subprocess.run(["gh", "release", "create", stable, *[str(folder / n) for n in names(version)], str(folder / manifest_name(version)),
                        "--repo", REPO, "--target", commit, "--latest",
                        "--title", f"RAK HA v{version}", "--notes", f"Owner approved exact candidate {tag}.\nAPK SHA-256: {approved}\nCandidate CI: {run_id}"],
                       check=True)

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    candidate = commands.add_parser("candidate")
    candidate.add_argument("--version", required=True)
    candidate.add_argument("--previous", required=True)
    commands.add_parser("promote")
    args = parser.parse_args()
    if args.command == "candidate":
        publish_candidate(args.version, args.previous)
    else:
        promote()
