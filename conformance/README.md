# Conformance fixtures

The toolkit has two implementations of the same interaction logic: Kotlin (the Android XR libraries) and C# (the Godot
plugin). This directory holds the recordings and expected results that keep them in step. Both test suites read the
**same files**: if one implementation gives a different result for a recording, its tests fail.

The expected files are produced by the Kotlin implementation and committed. A changed expected file means the
behaviour changed, so it shows up in review.

Spec version: **1**. Coordinates, units and the recording format are in [docs/spec](../docs/spec/README.md).

## Files

Every case has two files with the same stem:

| File | Content |
|---|---|
| `<case>.jsonl` | The input: a hand recording in the [recording format](../docs/recording.md) (header line, then one `HandsFrame` per line) |
| `<case>.expected.jsonl` | The scenario (first line) and the expected output, one line per input frame |

Cases may share a recording: the expected file names its recording (see `recording` below), so
`hold-short.expected.jsonl` can replay `pinch-tap.jsonl`.

### The scenario line

The first line of an expected file:

```json
{"format":"datamesh-xr-conformance","version":1,"recording":"stick-drag-right.jsonl","subject":"pinch-drag-stick",
 "hand":"right","config":{"travelM":0.06},"scene":{"frame":[0,0,0,0,0,0,1]},"tolerance":0.001}
```

| Key | Meaning |
|---|---|
| `format`, `version` | Always `datamesh-xr-conformance` and the spec version. A runner refuses a newer version |
| `recording` | The input file, relative to this directory |
| `subject` | What to run (see [Subjects](#subjects)) |
| `hand` | `left` or `right`: which hand of each frame the subject reads. Absent for subjects that read both |
| `config` | Overrides of the subject's config defaults, by the Kotlin property name (C# uses the same name in PascalCase). Missing keys keep the defaults of spec version 1. Nested configs are nested objects (`{"pinch":{"pinchM":0.025}}`) |
| `scene` | Fixed inputs the subject needs besides the hand: poses, buttons (see each subject) |
| `tolerance` | Absolute tolerance for continuous values. Default `0.001` |

A pose in `scene` uses the recording's pose layout: seven numbers, the position x, y, z in **millimetres** and the
rotation quaternion x, y, z, w. A rectangle is `[left, bottom, right, top]` in **millimetres** in the panel's local
frame.

### The expected lines

One line per frame of the recording, in order:

```json
{"i":12,"t":200,"active":true,"axes":[0.41237,0,0],"offset":[0.02891,0,0]}
```

`i` is the frame index (0-based) and `t` the frame's `t`. The other keys depend on the subject. Every key is either
**discrete** (booleans, integers, strings, `null`, and arrays of them) or **continuous** (non-integer numbers and arrays
of them), as listed per subject.

## How a runner replays a case

1. Read the scenario line; build the subject with its default config plus the overrides, and the scene.
2. Read the recording. Convert positions from millimetres to metres (divide by 1000). Do not interpolate.
3. Feed the frames **in order, once each**, with `timeMs = t` from the frame. Never read a wall clock. Time-based
   logic uses differences of these integer milliseconds (see each subject).
4. After each frame, compare the subject's output with the expected line of the same index:
   - discrete keys must be **equal on the same frame**;
   - continuous keys must be within `tolerance` (absolute). A `null` expected value must be `null`.
5. Report every mismatch with the case, frame index, key, expected and actual value. A case passes when every frame
   matches.

Kotlin computes in `Float`, so the C# core computes in `float` too. Even so, `exp` and rounding can differ in the last
bit, so a threshold crossing could move by a frame. The Kotlin generator therefore refuses to write a case where a
discrete decision depends on a value within `1e-4` of its threshold; recordings are made with a clear margin.

A runner that does not implement a subject reports the case as **skipped** with the subject's name, not as passed or
failed. The Godot plugin 0.1 implements `pinch`, `poke`, `pinch-drag-stick`, `tracking-grace`, `hold` and
`poke-or-pinch`.

## Shared definitions

These are used by several subjects. `hand` is the frame's hand selected by `hand`, or none if it is `null`.

- **Tracked**: `hand != null && hand.tracked` and both `THUMB_TIP` and `INDEX_TIP` are present.
- **Pinch gap** `d`: the distance from `THUMB_TIP` to `INDEX_TIP`, metres; undefined when not tracked.
- **Pinch point**: the midpoint of `THUMB_TIP` and `INDEX_TIP`.
- **Tip**: `INDEX_TIP`.
- **dt**: the time since the previous frame the logic saw, in milliseconds (an integer); seconds = `dt / 1000`.
- **blend(hz, dtMs)** = `1 - exp(-2 * PI * hz * dtMs / 1000)`.
- **shape(v, dead, travel)** = `sign(v) * clamp((|v| - dead) / max(travel - dead, 0.01), 0, 1)`.
- Vectors are written `[x, y, z]` in metres in expected files.

### PinchRecognizer (spec 1)

Config `PinchConfig(pinchM = 0.02, releaseM = 0.035)`, optional `AdaptivePinchRelease(openM = 0.015,
minAboveStartM = 0.003)` (off unless given).

```
not tracked                        -> pinching = false
not pinching: pinching = d < pinchM;            on start: closest = d
pinching:     closest = min(closest, d)
              limit = adaptive == null ? releaseM
                                       : min(max(closest + openM, pinchM + minAboveStartM), releaseM)
              pinching = d <= limit
```

## Subjects

### `pinch`

Reads both hands: one `PinchRecognizer` per hand. Config: the `PinchConfig` keys, plus `adaptive` (an
`AdaptivePinchRelease` object, or absent).
Output: `left`, `right` (discrete, booleans: pinching after this frame).

### `poke`

`PokeStateMachine` on one panel. Scene: `panel` (pose; the panel's local frame as in `PokeStateMachine`: +z out of the
face toward the user), `buttons` (a list of `{"rect":[l,b,r,t],"enabled":true}`). Input per frame: the hand's `Tip`
in the panel's local frame (`panel.inverseTransformPoint(tip)`), or `null` when not tracked. Config: the `PokeConfig`
keys.
Output: `phase` (discrete, list of `IDLE` / `NEAR` / `PRESSED` per button), `clicked` (discrete, index or `null`),
`proximity`, `depth` (continuous, lists per button).

### `pinch-drag-stick`

`PinchDragStick` on one hand. Scene: `frame` (pose; the axes' reference orientation, only its rotation is used).
Config: `PinchDragStickConfig` keys (`pinch`, `adaptive`, `travelM`, `deadZoneM`, `crossConeY`, `crossConeX`,
`smoothingHz`, `smoothingSpeedGain`, `openingFreezeSpeed`, `openingFreezeMs`, `lostGraceMs`).
Output: `active` (discrete), `anchor` (continuous vector or `null`), `offset`, `axes` (continuous vectors).

State: `pinch` (a PinchRecognizer with `config.pinch` and `config.adaptive`), `active`, `mustOpen`, `anchor`,
`drag`, `lastGap`, `opening` (m/s), `frozenMs`, `lastT` (time of the last tracked frame).

```
update(hand, t, frame):
  if not tracked:
      if active and lastT != null and t - lastT > lostGraceMs: release()
      (the PinchRecognizer is NOT fed: it keeps its last state)
      return State(active, anchor, offset = active ? drag : 0, axes = 0)
  dt = lastT == null ? 0 : t - lastT;  lastT = t
  wasPinching = pinch.pinching;  pinching = pinch.update(hand);  d = gap
  if not pinching: active = false; mustOpen = false; anchor = null; drag = 0
  else if not wasPinching and not mustOpen and not active:          // pinch start
      active = true; anchor = pinchPoint; drag = 0; lastGap = d; opening = 0; frozenMs = 0
  else if active and dt > 0:                                         // smoothing
      opening += ((d - lastGap) / (dt / 1000) - opening) * blend(12, dt);  lastGap = d
      if opening > openingFreezeSpeed: frozenMs += dt
      else: frozenMs = 0
      if frozenMs == 0 or frozenMs >= openingFreezeMs:
          change = (pinchPoint - anchor) - drag
          speed = |change| * smoothingHz * 2 * PI
          drag += change * blend(smoothingHz + smoothingSpeedGain * speed, dt)
  if not active: return State(false, null, 0, 0)
  local = inverse(frame.rotation).rotate(drag)
  axes = [ shape(local.x, max(deadZoneM, crossConeX * |local.y|), travelM),
           shape(local.y, max(deadZoneM, crossConeY * |local.x|), travelM),
           shape(local.z, deadZoneM, travelM) ]
  return State(true, anchor, drag, axes)

release():  active = false; anchor = null; drag = 0; mustOpen = pinch.pinching
```

`release()` is also public: the caller uses it to cancel (for example when the app pauses). After a release while the
hand still pinches (or was pinching when it was lost), a new stick starts only after the pinch has ended.

The frozen test reads: while the fingers open faster than `openingFreezeSpeed`, the drag holds still for at most
`openingFreezeMs`, then follows again.

### `tracking-grace`

`TrackingGrace(graceMs = 300)` on one hand, input `tracked` (the shared definition).

```
update(tracked, t):
  if tracked: lastTrackedT = t; return true
  return lastTrackedT != null and t - lastTrackedT <= graceMs
```

Output: `tracked` (discrete: the return value).

### `hold`

`HoldToConfirm(HoldConfig(holdMs = 600))` on one hand, input `pressed` = the hand's PinchRecognizer (config `pinch`,
default `PinchConfig()`). Config: `holdMs`, `pinch`.

```
update(pressed, t):
  if not pressed: start = null; done = false; return State(0, false)
  if start == null: start = t
  elapsed = t - start
  progress = done ? 1 : clamp(elapsed / holdMs, 0, 1)        (holdMs == 0 -> 1)
  fired = not done and elapsed >= holdMs;  if fired: done = true
  return State(progress, fired)
reset(): start = null; done = false
```

The first pressed frame has progress 0; `fired` is true on exactly one frame per press; after that progress stays 1
until the press ends.
Output: `pressed`, `fired` (discrete), `progress` (continuous).

### `poke-or-pinch`

`PokeOrPinchButtons` on one panel: a fingertip poke (exactly the `poke` subject) or a pinch made at a button. Scene:
as `poke`. Config: `poke` (the `PokeConfig` keys) and `nearPinch` (`NearPinchConfig(pinch = PinchConfig(),
aimMarginM = 0.02, aimDepthM = 0.06, aimGraceMs = 200)`).

Per frame, with `tip` and `point` (the pinch point) in the panel's local frame:

```
if not tracked: cancel pinch press (no click); poke.update(null); aimed = null; pinch NOT fed
else:
  wasPinching = pinch.pinching; pinching = pinch.update(hand)
  aimed = the enabled button with the smallest distance from its centre (z = 0) to tip or point, among those where
          that point lies within rect grown by aimMarginM on every side and |z| <= aimDepthM; ties: lower index
  if not pinching and aimed != null: lastAim = aimed; lastAimT = t
  if pinching and not wasPinching and pinchPressed == null and no button was PRESSED in the poke's
          result of the previous frame (this frame's poke update runs below):
      target = aimed ?: (lastAim if lastAim != null and t - lastAimT <= aimGraceMs and buttons[lastAim].enabled)
      pinchPressed = target
  if not pinching and pinchPressed != null:
      clicked = buttons[pinchPressed].enabled ? pinchPressed : null; pinchPressed = null
  poke result = poke.update(pinching or pinchPressed != null ? null : tip, buttons, t)
visuals = poke visuals, with buttons[pinchPressed] = PRESSED (proximity 1, depth 0)
clicked = the poke's click, else the pinch click from above
pressed = pinchPressed, else the index of a PRESSED poke visual, else null
```

A changed button list cancels both a poke and a pinch press. Output: as `poke`, plus `pressed` and `aimed` (discrete,
index or `null`).

### Kotlin-only subjects

The Kotlin suite may also check subjects the Godot plugin does not have yet (`palm-up`, `hand-menu`, `far-pointer`).
Each is documented here when it is added, with the same rules. A runner without them reports them as skipped. The
generator's margin guard does not apply to them (only the Kotlin implementation runs them).

#### `palm-up`

`PalmUpRecognizer` on the frame (both hands and the head). Config: the `PalmUpConfig` keys. Output: `shown`
(discrete, boolean), `side` (discrete, `left`, `right` or `null`).

#### `hand-menu`

`HandMenuEngine` (poke only, default configs) on the frame. Scene: `buttonCount` (integer, every button enabled) and
`metresPerDp` (the menu's scale). Config: none. Output: `shown` (discrete), `side` (discrete, `left`, `right` or
`null`), `clicked` (discrete, index or `null`), `phase` (discrete, list per button), `position` (continuous, the menu
panel's centre, or `null` while hidden). The case replays the sample's bundled recording
(`../sample/src/main/assets/recordings/hand-menu-poke.jsonl`).

#### `far-pointer`

`FarPointer` (default config) on one hand and the frame's head, with one `FarTarget` built from the scene: `panel` and
`buttons` as for `poke` (no bounds). Config: none. Output: `pinching` (discrete), `clicked` (discrete, `[target,
button]` or `null`), `phase` (discrete, list per button of the target).

## Adding or changing a case

1. Make the recording reproducibly (a test that scripts `SimulatedHandSource` on a virtual clock), or record real
   hands; commit the `.jsonl`.
2. Write the scenario line, then regenerate the expected file from the Kotlin implementation (see the Kotlin
   conformance test's KDoc for the command). The Kotlin cases are scripted in
   `toolkit-core/src/test/kotlin/com/datamesh/xr/toolkit/conformance/ConformanceCases.kt`; from the repository root,
   `./gradlew :toolkit-core:testDebugUnitTest --tests '*ConformanceTest*' -Pconformance.write=true` rewrites every
   recording and expected file, and the same command without the property verifies them.
3. Run both suites. Review the expected diff like code.
