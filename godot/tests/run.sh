#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Builds the Godot project and runs every headless test scene. CI runs exactly this.
# Usage: godot/tests/run.sh <path to the Godot .NET binary> [test scene names, default: all]
set -euo pipefail
godot="${1:?usage: run.sh <godot binary> [tests...]}"
shift
cd "$(dirname "$0")/.."
dotnet build DataMeshXrToolkitDemo.csproj -nologo -v quiet
# Import twice: the first run on a fresh checkout creates the script class cache the second one needs.
import_log=$(mktemp)
"$godot" --headless --path . --import > "$import_log" 2>&1 || true
"$godot" --headless --path . --import > "$import_log" 2>&1 || { cat "$import_log"; echo "Import failed"; exit 1; }
if [ $# -gt 0 ]; then tests=("$@"); else tests=(); for f in tests/test_*.tscn; do tests+=("$(basename "$f" .tscn)"); done; fi
failed=()
for t in "${tests[@]}"; do
  log=$(mktemp)
  status=0
  "$godot" --headless --path . "res://tests/$t.tscn" > "$log" 2>&1 || status=$?
  # A missing assembly or script error can exit 0 without running the test: require the PASS line too.
  if [ "$status" -eq 0 ] && grep -q '^XRTEST .* PASS ' "$log"; then
    grep '^XRTEST' "$log"
  else
    cat "$log"
    echo "FAILED $t (exit $status)"
    failed+=("$t")
  fi
done
if [ ${#failed[@]} -gt 0 ]; then echo "Failed: ${failed[*]}"; exit 1; fi
echo "All ${#tests[@]} Godot tests passed"
