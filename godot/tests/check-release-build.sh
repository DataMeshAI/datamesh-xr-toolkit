#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Checks that debug-only classes are left out of a release export. Builds the project in the ExportRelease
# configuration (what a release export compiles; it does not define DEBUG) and looks for each class's name in the
# assembly's metadata. As a control, the Debug build (the editor's, built by run.sh first) must contain each one, so
# the check cannot pass by looking at the wrong file.
# Usage: godot/tests/check-release-build.sh (from anywhere; run.sh calls it after its Debug build)
set -euo pipefail
cd "$(dirname "$0")/.."
DEBUG_ONLY=(XrDeviceCheck)
dotnet build DataMeshXrToolkitDemo.csproj -c ExportRelease -nologo -v quiet
python3 - "${DEBUG_ONLY[@]}" <<'PY'
import sys
# A type name is a NUL-terminated UTF-8 string in the metadata's #Strings heap.
def has(path, name):
    with open(path, "rb") as f:
        return b"\0" + name.encode() + b"\0" in f.read()
debug = ".godot/mono/temp/bin/Debug/DataMeshXrToolkitDemo.dll"
release = ".godot/mono/temp/bin/ExportRelease/DataMeshXrToolkitDemo.dll"
bad = []
for name in sys.argv[1:]:
    if not has(debug, name):
        bad.append(f"{name}: missing from the Debug build ({debug}), so the check proves nothing")
    if has(release, name):
        bad.append(f"{name}: in the release build ({release}); wrap it in #if DEBUG")
for b in bad:
    print(b)
if bad:
    sys.exit(1)
print(f"XRTEST release-build PASS ({', '.join(sys.argv[1:])} only in debug builds)")
PY
