#!/usr/bin/env python3
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

"""Checks that README.md states the released versions, so a version bump cannot leave it behind.

When VERSION_NAME in gradle.properties is a release (no -SNAPSHOT or other suffix), README.md must:
- say `**Status: <major>.<minor> ...**`;
- pin `val xrToolkit = "<VERSION_NAME>"` in the install snippet;
- have a roadmap entry `**New in <major>.<minor>**`.

The Godot plugin's version comes from godot/addons/datamesh_xr_toolkit/plugin.cfg (`version="x.y.z"`). README.md must
name it as `Godot plugin <major>.<minor>` in the status line and as `currently **<major>.<minor>**` in the Godot
section.

While VERSION_NAME is a snapshot, only the Godot checks run. No network.

Usage: python3 scripts/check-readme.py [repo root]. Exits with 1 and lists each problem.
python3 scripts/check-readme.py --self-test checks that a stale status, install version, roadmap entry and Godot
version are each reported, on in-memory copies (no files are written).
"""

import re
import sys
from pathlib import Path


def read_version(root: Path) -> str:
    m = re.search(r"^VERSION_NAME=(\S+)", (root / "gradle.properties").read_text(encoding="utf-8"), re.M)
    if not m:
        raise SystemExit("gradle.properties: VERSION_NAME not found")
    return m.group(1)


def read_godot_version(root: Path) -> str:
    cfg = root / "godot" / "addons" / "datamesh_xr_toolkit" / "plugin.cfg"
    m = re.search(r'^version="([^"]+)"', cfg.read_text(encoding="utf-8"), re.M)
    if not m:
        raise SystemExit(f"{cfg}: version not found")
    return m.group(1)


def minor(version: str) -> str:
    parts = version.split("-")[0].split(".")
    return ".".join(parts[:2])


def problems(readme: str, version: str, godot: str) -> list[str]:
    found = []
    release = re.fullmatch(r"\d+\.\d+\.\d+", version) is not None
    status = re.search(r"\*\*Status: ([^*]+)\*\*", readme)
    if not status:
        found.append("README.md: no '**Status: ...**' line")
    if release:
        mm = minor(version)
        if status and not status.group(1).startswith(f"{mm} "):
            found.append(f"README.md: status says '{status.group(1).strip()}', expected {mm} (VERSION_NAME {version})")
        pins = re.findall(r'val xrToolkit = "([^"]+)"', readme)
        if not pins:
            found.append('README.md: no install snippet with val xrToolkit = "..."')
        for pin in pins:
            if pin != version:
                found.append(f'README.md: install snippet pins "{pin}", expected "{version}"')
        if f"**New in {mm}**" not in readme:
            found.append(f"README.md: roadmap has no '**New in {mm}**' entry")
    gm = minor(godot)
    if status and f"Godot plugin {gm}" not in status.group(1):
        found.append(f"README.md: status line does not say 'Godot plugin {gm}' (plugin.cfg {godot})")
    if f"currently **{gm}**" not in readme:
        found.append(f"README.md: Godot section does not say 'currently **{gm}**' (plugin.cfg {godot})")
    return found


def self_test(root: Path) -> int:
    readme = (root / "README.md").read_text(encoding="utf-8")
    version, godot = read_version(root), read_godot_version(root)
    if problems(readme, version, godot):
        print("self-test: the real README already fails; fix it first")
        return 1
    mm, gm = minor(version), minor(godot)
    cases = {
        "stale status": readme.replace(f"**Status: {mm} ", "**Status: 0.0 ", 1),
        "stale install pin": readme.replace(f'val xrToolkit = "{version}"', 'val xrToolkit = "0.0.0"', 1),
        "missing roadmap entry": readme.replace(f"**New in {mm}**", "**New in 0.0**", 1),
        "stale Godot version": readme.replace(f"currently **{gm}**", "currently **0.0**", 1),
    }
    failed = 0
    for name, text in cases.items():
        if text == readme or not problems(text, version, godot):
            print(f"self-test: '{name}' was not reported")
            failed += 1
    if not failed:
        print(f"self-test: {len(cases)} broken copies, each reported")
    return 1 if failed else 0


def main() -> int:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    root = Path(args[0]) if args else Path(__file__).resolve().parent.parent
    if "--self-test" in sys.argv:
        return self_test(root)
    found = problems((root / "README.md").read_text(encoding="utf-8"), read_version(root), read_godot_version(root))
    for p in found:
        print(p)
    if not found:
        print("README.md states the current versions")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
