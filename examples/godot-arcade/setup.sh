#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Puts the two add-ons this example needs into addons/ (git ignores both):
#  - the DataMesh XR Toolkit add-on, copied from this repository's godot/addons/;
#  - Godot XR Tools 4.5.2 (MIT, https://github.com/GodotVR/godot-xr-tools), downloaded once and checked against a
#    pinned SHA-256. A different hash stops the script and nothing is unpacked.
# Usage: ./setup.sh [cache dir for the download, default: .cache]
set -euo pipefail
cd "$(dirname "$0")"
XR_TOOLS_VERSION=4.5.2
XR_TOOLS_SHA256=dce96ebdf31f031018724c0ba48049302c7337d0609fed457bcf11e3f3275799
XR_TOOLS_URL="https://github.com/GodotVR/godot-xr-tools/releases/download/${XR_TOOLS_VERSION}/godot-xr-tools.zip"
cache="${1:-.cache}"
mkdir -p addons "$cache"

# The toolkit add-on: a fresh copy each time, so the example follows the repository.
mkdir -p addons/datamesh_xr_toolkit
cp -R ../../godot/addons/datamesh_xr_toolkit/. addons/datamesh_xr_toolkit/

# Godot XR Tools: download, verify, unpack only the add-on folder.
if [ ! -f addons/godot-xr-tools/plugin.cfg ] || ! grep -q "version=\"${XR_TOOLS_VERSION}\"" addons/godot-xr-tools/plugin.cfg; then
  zip="$cache/godot-xr-tools-${XR_TOOLS_VERSION}.zip"
  [ -f "$zip" ] || curl -fsSL -o "$zip.part" "$XR_TOOLS_URL"
  [ -f "$zip" ] || mv "$zip.part" "$zip"
  actual=$( (command -v sha256sum >/dev/null && sha256sum "$zip" || shasum -a 256 "$zip") | cut -d' ' -f1)
  if [ "$actual" != "$XR_TOOLS_SHA256" ]; then
    echo "Godot XR Tools: SHA-256 mismatch for $zip (got $actual, want $XR_TOOLS_SHA256); not unpacking" >&2
    exit 1
  fi
  unpack=$(mktemp -d)
  unzip -q "$zip" 'godot-xr-tools/addons/godot-xr-tools/*' -d "$unpack"
  mkdir -p addons/godot-xr-tools
  cp -R "$unpack/godot-xr-tools/addons/godot-xr-tools/." addons/godot-xr-tools/
fi
echo "addons ready: datamesh_xr_toolkit $(grep '^version' addons/datamesh_xr_toolkit/plugin.cfg), godot-xr-tools ${XR_TOOLS_VERSION}"
