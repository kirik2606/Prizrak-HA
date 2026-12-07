#!/usr/bin/env python3
"""Read-only known-vulnerability lookup of the resolved release SBOM; CI only."""
import json
import re
import sys
import time
import urllib.request
from pathlib import Path

bom = json.loads(Path(sys.argv[1]).read_text())
components = bom["components"]
packages = sorted({c["purl"] for c in components if c.get("purl", "").startswith("pkg:maven/")})
if not packages or len(packages) != len(components):
    raise SystemExit("OSV: incomplete Maven package inventory")
pending = [{"package": {"purl": p}} for p in packages]
findings = set()
while pending:
    batch, pending = pending[:100], pending[100:]
    body = json.dumps({"queries": batch}).encode()
    request = urllib.request.Request("https://api.osv.dev/v1/querybatch", data=body, headers={"Content-Type": "application/json", "User-Agent": "RAK-HA-CI"}, method="POST")
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                results = json.load(response)["results"]
            break
        except (OSError, ValueError, KeyError):
            if attempt == 2:
                raise
            time.sleep(2 ** attempt)
    if len(results) != len(batch):
        raise SystemExit("OSV: incomplete response")
    for query, result in zip(batch, results):
        purl = query["package"]["purl"]
        for vuln in result.get("vulns", []):
            ident = vuln["id"]
            if not re.fullmatch(r"[A-Za-z0-9._-]+", ident):
                raise SystemExit("OSV: unexpected advisory ID")
            findings.add((purl, ident))
        if result.get("next_page_token"):
            pending.append({**query, "page_token": result["next_page_token"]})
print(f"OSV: checked {len(packages)} resolved Maven packages; {len(findings)} package/advisory matches.")
for purl, ident in sorted(findings):
    print(f"{purl}: https://osv.dev/vulnerability/{ident}")
if findings:
    print("::warning::OSV advisory matches require review; this report is not an exploitability assessment.")
    sys.exit(1)
