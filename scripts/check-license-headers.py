#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 yeideal
# SPDX-License-Identifier: Apache-2.0

"""Verify project-owned tracked files, while preserving upstream notices."""
from pathlib import Path
import hashlib
import subprocess
import sys
import tomllib
import zipfile
import argparse

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--apk", type=Path, help="Verify exact bundled license texts in an assembled APK")
args = parser.parse_args()
files = subprocess.check_output(["git", "ls-files", "-z"], cwd=root).decode().split("\0")
owned_suffixes = {".kt", ".kts", ".py", ".xml", ".yml", ".yaml", ".toml", ".properties", ".pro", ".md", ".sh"}
upstream = {"gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar"}
meta = tomllib.loads((root / "REUSE.toml").read_text())
annotated = {path for rule in meta["annotations"] for path in rule["path"]}
issues = []
checked = 0
for name in files:
    if not name:
        continue
    if name in upstream:
        if name != "gradle/wrapper/gradle-wrapper.jar" and "Licensed under the Apache License" not in (root / name).read_text()[:2000]:
            issues.append(f"Missing original Gradle license: {name}")
        continue
    if name.startswith(("LICENSES/", "third-party-licenses/")) or name in {"LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.txt"}:
        continue
    if Path(name).suffix in owned_suffixes or Path(name).name == ".gitignore" or name == "runtime-components.txt":
        # Accept valid future copyright years/holders; require license identifier.
        head = (root / name).read_text(encoding="utf-8")[:600]
        if "SPDX-FileCopyrightText:" not in head or "SPDX-License-Identifier: Apache-2.0" not in head:
            issues.append(f"Missing Apache-2.0 SPDX header: {name}")
        checked += 1
    elif name not in annotated:
        issues.append(f"Unclassified tracked file: {name}; add an exact-path REUSE annotation or header")
if hashlib.sha256((root / "LICENSE").read_bytes()).hexdigest() != "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30":
    issues.append("Root Apache-2.0 text differs from official license")
if (root / "LICENSES/Apache-2.0.txt").read_bytes() != (root / "LICENSE").read_bytes():
    issues.append("SPDX license copy differs from root LICENSE")
if args.apk:
    legal = {f"assets/licenses/{name}": root / name
             for name in ("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.txt", "runtime-components.txt")}
    legal.update({f"assets/licenses/third-party/{p.name}": p
                  for p in (root / "third-party-licenses").glob("*.txt")})
    with zipfile.ZipFile(args.apk) as archive:
        bundled = {name for name in archive.namelist() if name.startswith("assets/licenses/") and not name.endswith("/")}
        if bundled != set(legal):
            issues.append(f"Bundled license paths differ: missing={set(legal) - bundled}, extra={bundled - set(legal)}")
        for asset, source in legal.items():
            if asset in bundled and archive.read(asset) != source.read_bytes():
                issues.append(f"Bundled license bytes differ: {asset}")
    if not issues:
        print(f"Verified {len(legal)} bundled legal texts byte-for-byte: {args.apk.name}")
if issues:
    print("\n".join(issues), file=sys.stderr)
    sys.exit(1)
print(f"Verified {checked} project-owned text files and classified binary assets.")
