#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Sets up the add-ons, builds the example and runs its headless test scenes at a fixed 60 fps (XR Tools measures the
# throw from frame times). CI runs exactly this.
# Usage: examples/godot-arcade/tests/run.sh <path to the Godot .NET binary> [setup cache dir]
set -euo pipefail
godot="${1:?usage: run.sh <godot binary> [cache dir]}"
cd "$(dirname "$0")/.."
./setup.sh "${2:-.cache}"
dotnet build GodotArcade.csproj -nologo -v quiet
# Import twice: the first run on a fresh checkout creates the script class cache the second one needs.
import_log=$(mktemp)
"$godot" --headless --path . --import > "$import_log" 2>&1 || true
"$godot" --headless --path . --import > "$import_log" 2>&1 || { cat "$import_log"; echo "Import failed"; exit 1; }
failed=()
for f in tests/test_*.tscn; do
  t=$(basename "$f" .tscn)
  log=$(mktemp)
  status=0
  "$godot" --headless --fixed-fps 60 --path . "res://tests/$t.tscn" > "$log" 2>&1 || status=$?
  if [ "$status" -eq 0 ] && grep -q '^XRTEST .* PASS ' "$log"; then
    grep '^XRTEST' "$log"
  else
    cat "$log"
    echo "FAILED $t (exit $status)"
    failed+=("$t")
  fi
done
if [ ${#failed[@]} -gt 0 ]; then echo "Failed: ${failed[*]}"; exit 1; fi
echo "All arcade tests passed"
