#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Renders the Godot documentation screenshots (docs/images/godot-*.png) from the self-playing demo on the virtual
# clock. Needs a display (it renders; it cannot run headless).
# Usage: godot/tests/screenshots.sh <path to the Godot .NET binary> [output directory, default docs/images]
set -euo pipefail
godot="${1:?usage: screenshots.sh <godot binary> [output dir]}"
cd "$(dirname "$0")/.."
out="$(cd "${2:-../docs/images}" && pwd)"
dotnet build DataMeshXrToolkitDemo.csproj -nologo -v quiet
"$godot" --headless --path . --import > /dev/null 2>&1 || true
"$godot" --path . --resolution 1280x720 res://tests/screenshots.tscn -- "--out=$out" 2>&1 | grep '^screenshot'
