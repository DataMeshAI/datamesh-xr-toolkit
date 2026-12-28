#!/usr/bin/env bash
# Copyright 2026 DataMesh
# SPDX-License-Identifier: Apache-2.0
#
# Regenerates the UX building-block previews: the short looping videos on the documentation site's gallery
# (docs/assets/blocks/<clip>.mp4, .webm and a .webp poster) and the animated WebP previews in README.md
# (docs/images/blocks/<clip>.webp). Run it when a component's look changes, and commit the results.
#
# 1. Kotlin: the sample's BlockFramesTest (Robolectric, on the JVM) plays each demo or scripted scene on the main
#    looper's virtual clock and writes PNG frames; no device or emulator is needed, and the frames are the same on
#    every run.
# 2. Godot (only when GODOT is set): the demo's self-playing script on its 16 ms virtual clock
#    (godot/tests/Screenshots.cs --frames). It renders, so it needs a display (not headless) and the .NET SDK the
#    project targets.
# 3. Android XR emulator (only when EMULATOR is set): 3D content (SceneCore glTF models) that Robolectric cannot render.
#    EMULATOR lists screen recordings made on the emulator, "<clip>=<file.mp4>[@<speed>]" separated by spaces, for
#    example EMULATOR="manipulation-3d=manip.mp4@2 placement-3d=place.mp4". Record one with
#    `adb shell screenrecord /sdcard/<clip>.mp4` while you play the scene in the sample's Device mode (drive the hands with
#    the emulator's own controls, or with simulated hands as in docs/sim.md), then `adb pull` it. The script takes 15 fps
#    frames from it, sped up <speed> times (default 1), into <work>/emulator/<clip>, even with SKIP_RECORD=1.
# 4. ffmpeg crops, scales and encodes the frames (the CLIPS table below).
#
# Usage: scripts/record-blocks.sh [work dir, default build/blocks]
# Environment: FFMPEG (default: ffmpeg on PATH, with libx264, libvpx-vp9 and libwebp), GODOT (path to the Godot .NET
# binary; Godot clips are skipped when unset), EMULATOR (see 3; emulator clips are skipped when unset), SKIP_RECORD=1 (encode the frames already in the work dir),
# ONLY="<clip> <clip>" (encode only these clips).
# CI does not run this: the previews are committed assets.
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"
work="${1:-build/blocks}"
mkdir -p "$work"
work="$(cd "$work" && pwd)"
ffmpeg="${FFMPEG:-ffmpeg} -nostdin"
videos="$root/docs/assets/blocks"
readme="$root/docs/images/blocks"
mkdir -p "$videos" "$readme"

if [ "${SKIP_RECORD:-}" != 1 ]; then
  ./gradlew -q :sample:testDebugUnitTest --tests '*BlockFramesTest' "-Pblocks=$work/kotlin"
  if [ -n "${GODOT:-}" ]; then
    (cd godot && dotnet build DataMeshXrToolkitDemo.csproj -nologo -v quiet \
      && { "$GODOT" --headless --path . --import > /dev/null 2>&1 || true; } \
      && "$GODOT" --path . --resolution 1280x720 res://tests/screenshots.tscn -- "--frames=$work/godot" | grep -c '^screenshot')
  fi
fi
# Emulator recordings are taken apart whenever EMULATOR is set (SKIP_RECORD does not skip them).
for entry in ${EMULATOR:-}; do
  clip="${entry%%=*}"; file="${entry#*=}"; speed=1
  if [[ "$file" == *@* ]]; then speed="${file##*@}"; file="${file%@*}"; fi
  if [ -n "$(find "$work/emulator/$clip" -name 'f*.png' 2>/dev/null | head -1)" ]; then
    echo "$work/emulator/$clip already has frames: use a new work dir, or run without EMULATOR (SKIP_RECORD=1) to encode them" >&2; exit 1
  fi
  mkdir -p "$work/emulator/$clip"
  $ffmpeg -v error -y -i "$file" -vf "setpts=PTS/$speed,fps=15" -start_number 0 "$work/emulator/$clip/f%04d.png"
  echo "$clip: $(find "$work/emulator/$clip" -name 'f*.png' | wc -l | tr -d ' ') emulator frames from $file"
done

# clip | frames (kotlin, godot or emulator: the clip's own; kotlin/<clip>: another clip's) | ffmpeg filter before scaling (crop in source pixels) | readme (1: also an animated
# WebP for README.md) | poster frame (index)
# Kotlin frames are 1.5 px per dp (hdpi); Godot frames 1280 x 720; emulator frames 2558 x 2558 (the Android XR
# emulator's screen recording). The Godot demo's label row holds sample text in
# other scripts (right-to-left and CJK rendering checks); the mask keeps it out of the previews.
godot_crop="drawbox=x=0:y=0:w=iw:h=281:color=black:t=fill,crop=880:420:220:260"
CLIPS="
pressable-button|kotlin|crop=840:330:0:60|1|36
hand-menu|kotlin|crop=840:780:0:40|1|36
near-menu|kotlin|crop=1080:1100:0:295|1|50
far-pinch|kotlin|crop=1080:890:0:290|1|21
object-manipulation|kotlin|crop=1080:1000:0:200|1|10
focus-list|kotlin|crop=900:720:0:240|1|10
manipulation-grab|kotlin|crop=1080:1000:0:200|0|20
bounds-control|kotlin|crop=1080:1000:0:200|0|30
two-hand-scale|kotlin|crop=1080:1000:0:200|0|50
manipulation-constraints|kotlin|crop=1080:1150:0:200|0|20
tap-to-place|kotlin|crop=1080:1100:0:295|0|40
controls|kotlin|null|0|40
lists-flick|kotlin|crop=760:560:0:190|0|30
dialog|kotlin|crop=760:400:40:30|0|28
hand-coach|kotlin|crop=1080:1100:0:200|0|20
say-it-heard|kotlin|crop=1080:1100:0:200|0|30
dwell-ring|kotlin|crop=1080:280:0:1165|0|16
directional-arrow|kotlin|crop=1080:300:0:550|0|20
surface-magnetism|kotlin|crop=1080:300:0:860|0|40
constant-view-size|kotlin/surface-magnetism|crop=1080:290:0:240|0|40
pinch-drag-stick|kotlin|crop=720:440:0:110|0|30
hold-to-confirm|kotlin|crop=720:440:0:110|0|30
diagnostics|kotlin|null|0|30
recording-replay|kotlin|crop=1080:1050:0:200|0|30
themes|kotlin|null|0|0
godot-hand-menu|godot|$godot_crop|0|20
godot-far-ray|godot|$godot_crop|0|13
godot-manipulation|godot|$godot_crop|0|30
godot-stick-buttons|godot|$godot_crop|0|30
manipulation-3d|emulator|crop=1300:1150:1150:380|0|140
placement-3d|emulator|crop=1100:800:1090:1700|0|170
"

encode() {
  local name="$1" frames="$2" filter="$3" readme_too="$4" poster="$5"
  local src="$work/$frames/$name"
  [[ "$frames" == */* ]] && src="$work/$frames"  # another clip's frames, cropped differently
  [ -d "$src" ] || { echo "skip $name (no frames in $src)"; return; }
  local count; count=$(find "$src" -name 'f*.png' | wc -l | tr -d ' ')
  local pre="$filter"; [ "$pre" = null ] && pre="null"
  if [ "$count" -le 1 ]; then
    # A still (the theme presets): one WebP image.
    $ffmpeg -v error -y -i "$src/f0000.png" -vf "$pre,scale='min(1280,iw)':-2:flags=lanczos" -c:v libwebp -quality 85 "$videos/$name.webp"
    echo "$name: still"
    return
  fi
  local vf="$pre,scale='min(640,iw)':-2:flags=lanczos"
  # Masters for the site: H.264 MP4 (every browser) and VP9 WebM (smaller), muted, 15 fps, looped by the page.
  $ffmpeg -v error -y -framerate 15 -i "$src/f%04d.png" -vf "$vf,format=yuv420p" -an \
    -c:v libx264 -preset veryslow -crf 26 -tune animation -movflags +faststart "$videos/$name.mp4"
  $ffmpeg -v error -y -framerate 15 -i "$src/f%04d.png" -vf "$vf,format=yuv420p" -an \
    -c:v libvpx-vp9 -b:v 0 -crf 40 -row-mt 1 -deadline good "$videos/$name.webm"
  $ffmpeg -v error -y -i "$src/$(printf 'f%04d.png' "$poster")" -vf "$vf" -c:v libwebp -quality 80 "$videos/$name.poster.webp"
  if [ "$readme_too" = 1 ]; then
    # README.md: an animated WebP (GitHub shows it inline), lossy, looping.
    $ffmpeg -v error -y -framerate 15 -i "$src/f%04d.png" -vf "$pre,scale='min(560,iw)':-2:flags=lanczos" \
      -c:v libwebp_anim -lossless 0 -quality 70 -compression_level 6 -loop 0 "$readme/$name.webp"
  fi
  echo "$name: $count frames"
}

echo "$CLIPS" | while IFS='|' read -r name frames filter readme_too poster; do
  [ -n "$name" ] || continue
  if [ -n "${ONLY:-}" ] && [[ " $ONLY " != *" $name "* ]]; then continue; fi
  encode "$name" "$frames" "$filter" "$readme_too" "$poster"
done
du -ch "$videos"/* | tail -1 | sed 's/total/site previews (docs\/assets\/blocks)/'
du -ch "$readme"/* | tail -1 | sed 's/total/README previews (docs\/images\/blocks)/'
