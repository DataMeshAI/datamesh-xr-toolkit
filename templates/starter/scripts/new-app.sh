#!/bin/sh
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0

# Renames this starter project: the package and application ID (com.example.xrstarter), the app name (XR Starter) and
# the Gradle project name (xr-starter). It only replaces text and moves the package directories; it deletes nothing.
#
# Usage: scripts/new-app.sh <package> <AppName>
#   scripts/new-app.sh com.acme.inspect "Site Inspect"

set -eu

OLD_PACKAGE="com.example.xrstarter"
OLD_NAME="XR Starter"
OLD_PROJECT="xr-starter"

if [ $# -ne 2 ]; then
    echo "Usage: $0 <package> <AppName>   (for example: $0 com.acme.inspect \"Site Inspect\")" >&2
    exit 2
fi
PACKAGE="$1"
NAME="$2"

if ! printf '%s\n' "$PACKAGE" | grep -Eq '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$'; then
    echo "Not a valid package name: '$PACKAGE' (lower case, at least two parts, for example com.acme.inspect)" >&2
    exit 2
fi
if ! printf '%s\n' "$NAME" | grep -Eq '^[A-Za-z0-9][A-Za-z0-9 _-]*$'; then
    echo "Not a valid app name: '$NAME' (letters, digits, spaces, '_' and '-')" >&2
    exit 2
fi
PROJECT=$(printf '%s' "$NAME" | tr 'A-Z' 'a-z' | tr ' _' '--')

cd "$(dirname "$0")/.."
OLD_DIR=$(printf '%s' "$OLD_PACKAGE" | tr '.' '/')
NEW_DIR=$(printf '%s' "$PACKAGE" | tr '.' '/')
if [ -z "$(find app/src -type d -path "*/kotlin/$OLD_DIR" 2>/dev/null)" ]; then
    echo "No sources under app/src/*/kotlin/$OLD_DIR: this project has been renamed already." >&2
    exit 1
fi

# 1. Text: every text file except this script, the wrapper jar and build output.
escape() { printf '%s' "$1" | sed 's/[.[\*^$/&]/\\&/g'; }
SED_SCRIPT="s/$(escape "$OLD_PACKAGE")/$(escape "$PACKAGE")/g
s/$(escape "$OLD_NAME")/$(escape "$NAME")/g
s/$(escape "$OLD_PROJECT")/$(escape "$PROJECT")/g"
find . -type f \
    ! -path './.git/*' ! -path '*/build/*' ! -path './.gradle/*' ! -path './.kotlin/*' ! -path './.idea/*' \
    ! -name '*.jar' ! -name 'new-app.sh' -print | while IFS= read -r file; do
    if grep -Iq -e "$OLD_PACKAGE" -e "$OLD_NAME" -e "$OLD_PROJECT" "$file"; then
        # sed to a temporary file, then copy it back over the original, which keeps the file's permissions.
        tmp="$file.new-app.tmp"
        sed "$SED_SCRIPT" "$file" > "$tmp"
        cat "$tmp" > "$file"
        rm -f "$tmp"
        echo "updated $file"
    fi
done

# 2. Package directories: src/<source set>/kotlin/com/example/xrstarter -> src/<source set>/kotlin/<new package>.
# Moved through a temporary name, so a new package inside the old one works too. Empty parent directories stay.
find app/src -type d -path "*/kotlin/$OLD_DIR" | while IFS= read -r dir; do
    root="${dir%/"$OLD_DIR"}"
    mv "$dir" "$root/.new-app-move"
    mkdir -p "$(dirname "$root/$NEW_DIR")"
    mv "$root/.new-app-move" "$root/$NEW_DIR"
    echo "moved $dir -> $root/$NEW_DIR"
done

echo "Done: package $PACKAGE, app name \"$NAME\", project $PROJECT. Next: ./gradlew assembleDebug testDebugUnitTest"
