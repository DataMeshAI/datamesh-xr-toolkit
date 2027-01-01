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
discrete decision depends on a value within `1e-4` of its threshold; recordings are made with a clear margin. The
guard covers every subject except `anchor-arrow`, whose cases are scripted with margins of at least a degree
instead.

A runner that does not implement a subject reports the case as **skipped** with the subject's name, not as passed or
failed. The Godot plugin implements every subject: `pinch`, `poke`, `pinch-drag-stick`, `tracking-grace`, `hold` and
`poke-or-pinch` since 0.1, `palm-up`, `hand-menu` and `far-pointer` since 0.2, and the UI description cases'
`ui-parse`, `ui-place` and the script subjects `anchor-arrow` and `beside-anchor` since 0.7 (0.6 was never
released), and `view-transition` ([view transition cases](#view-transition-cases)) and `ui-probe`
([UI probe cases](#ui-probe-cases)) since 0.7.1, and the game kit's `flight-sticks` ([flight sticks](#flight-sticks))
since 0.9.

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
`smoothingHz`, `smoothingSpeedGain`, `openingFreezeSpeed`, `openingFreezeMs`, `lostGraceMs`), plus `followHand` (default
`false`), which is a property of the stick rather than of its config.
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

With `followHand` on, the axes are measured from a centre that trails the hand. `center` (tracking space, relative to
`anchor`) is 0 when a stick starts or ends, and stays 0 while `followHand` is off:

```
follow(c, hand, travel) = clamp(clamp(c, hand - travel, hand + travel), min(0, hand), max(0, hand))
remaining(rest, hand)   = hand == 0 ? 1 : rest / hand

old   = inverse(frame.rotation).rotate(center)
moved = [ follow(old.k, local.k, travelM) for k in x, y, z ];  center = frame.rotation.rotate(moved)
rest  = local - moved
axes  = [ shape(rest.x, max(deadZoneM, crossConeX * |local.y| * remaining(rest.x, local.x)), travelM),
          shape(rest.y, max(deadZoneM, crossConeY * |local.x| * remaining(rest.y, local.y)), travelM),
          shape(rest.z, deadZoneM, travelM) ]
```

The frozen test reads: while the fingers open faster than `openingFreezeSpeed`, the drag holds still for at most
`openingFreezeMs`, then follows again.

### `flight-sticks`

The game kit's `FlightSticks` (`toolkit-kit-game`; in the Godot plugin, `DataMesh.Xr.Kit.Game`): two `PinchDragStick`s,
one per hand, shaped per axis or radially. It reads both hands (no `hand`). Config: the keys of `FlightSticksConfig`,
over the defaults of `FlightSticks.Mode2Hands` (not of the plain types): `left` and `right` (`PinchDragStickConfig`
objects over the preset's sticks: `smoothingHz` 3 and 6, `adaptive` on), `yaw` (`travelM` 0.07, `deadZoneM` 0.015,
`crossCone` 0.45, `expo` 0.5), `throttle` (0.06, 0.008, 0.3, 0), `roll` and `pitch` (0.06, 0.008, 0, 0), and
`rightRadial` (0.06, 0.008, 0, 0; `null` shapes the right hand per axis). Scene: `leftFrame` and `rightFrame` (poses;
only their rotations are used; identity when absent).
Output: `left`, `right` (discrete: whether that hand's stick is active), `throttle`, `yaw`, `pitch`, `roll`
(continuous).

```
axis(along, across, s):  dead = max(s.deadZoneM, s.crossCone * across)
                         v = shape(along, dead, s.travelM)
                         return s.expo == 0 ? v : v * (1 - s.expo + s.expo * v * v)
perAxis(offset, frame, x, y, z):
  l = inverse(frame.rotation).rotate(offset)
  return [ axis(l.x, |l.y|, x), axis(l.y, |l.x|, y), axis(l.z, max(|l.x|, |l.y|), z) ]
radial(offset, frame, s):
  l = inverse(frame.rotation).rotate(offset);  length = sqrt(l.x^2 + l.z^2)
  k = length > 0 ? axis(length, 0, s) / length : 0
  return [ l.x * k, 0, l.z * k ]

update(frame):
  L = left.update(frame.left, t, leftFrame);  R = right.update(frame.right, t, rightFrame)   // the pinch-drag-stick subject
  throttle = yaw = pitch = roll = 0
  if L.active and frame.left is tracked:
      a = perAxis(L.offset, leftFrame, yaw, throttle, AxisShape());  yaw = a.x;  throttle = a.y
  if R.active and frame.right is tracked:
      a = rightRadial != null ? radial(R.offset, rightFrame, rightRadial) : perAxis(R.offset, rightFrame, roll, AxisShape(), pitch)
      roll = a.x;  pitch = -a.z
  return left = L.active, right = R.active, throttle, yaw, pitch, roll
```

"Tracked" is the shared definition, on this frame: during a stick's loss grace the stick stays active, but its axes
are 0. `AxisShape()` is the plain default shape (its output is not used). With default shapes, `perAxis` equals the
stick's own axes. The cases follow the rules a two-hand flight game checks with fake hands: `flight-slant-right`,
`flight-slant-left` and `flight-slant-down` (a push 20 degrees off vertical climbs or descends without yaw),
`flight-drift` (a drift of 14 mm moves nothing; `flight-drift-linear` is the same with yaw's dead zone at 8 mm and no
cone, so it yaws), `flight-sideways` (only yaw, with the expo; `flight-sideways-no-expo` without),
`flight-climb-yaw`, `flight-release` (letting go while the pinch point slides does not twist), `flight-lost-short`
and `flight-lost-long` (0 at once while lost; carries on after 200 ms; after 500 ms a new pinch is needed),
`flight-right-radial`, `flight-right-per-axis` and `flight-right-turned` (the right hand radial, per axis, and in a
turned frame), and `flight-two-hands` (both at once, at irregular frame intervals).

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

### `palm-up`

`PalmUpRecognizer` on the frame (both hands and the head). Config: the `PalmUpConfig` keys (`facingAngleDeg = 45`,
`hideAngleDeg = 60`, `openDistanceM = 0.07`, `dwellMs = 300`, `graceMs = 500`). In the cases both hands may show
(`sides` = both) and the pinch check is off (`pinchSuppressM = 0`).
Output: `shown` (discrete, boolean), `side` (discrete, `left`, `right` or `null`).

`eye` is the head pose's position. Hands are tried in the order `left`, `right`. Here "tracked" is the hand's own
`tracked` flag, not the shared **Tracked** definition (which also needs both tips).

```
palmIfUp(hand, maxAngleDeg):                  // the PALM pose, or none
  none if hand == null, not hand.tracked, no head, or no PALM joint
  none if any of INDEX_TIP, MIDDLE_TIP, RING_TIP is missing
  open = mean of |tip - palm.position| over those three tips
  none if not (open > openDistanceM)  or  pinching(hand)
  normal = palm.rotation.rotate([0, -1, 0])          // the palm faces -Y of the PALM joint
  angle  = degrees(acos(clamp(normal . normalize(eye - palm.position), -1, 1)))
  return angle < maxAngleDeg ? palm : none
pinching(hand) = pinchSuppressM > 0 and hand tracked with both tips and |THUMB_TIP - INDEX_TIP| < pinchSuppressM

update(frame, t):
  if shownSide != null:
      if shownSide not in sides or pinching(hand(shownSide)): shownSide = null; lastPalm = null; candidate = null; return
      palm = palmIfUp(hand(shownSide), hideAngleDeg)
      if palm: lastPalm = palm; lastGoodT = t; return               // still shown
      if hand(shownSide) is tracked and has PALM: lastPalm = its PALM
      if t - lastGoodT < graceMs: return                           // grace: still shown
      shownSide = null; lastPalm = null; candidate = null
  order = [candidate] (if not null), then the other sides in the order left, right
  next = the first side of order in sides with palmIfUp(hand(side), facingAngleDeg) != none, else null
  if next != candidate: candidate = next; candidateSinceT = t
  if next != null and t - candidateSinceT >= dwellMs: shownSide = next; lastGoodT = t; lastPalm = hand(next).PALM
result: shown = shownSide != null, side = shownSide, palm = lastPalm
```

### `hand-menu`

`HandMenuEngine` (poke only, default configs: `PalmUpConfig()`, `PokeConfig()`, `HandConstraintConfig(palmHalfWidthM =
0.04, gapM = 0.03, raiseM = 0.02)`, `smoothingHalfLifeMs = 60`) on the frame. Scene: `buttonCount` (integer, every
button enabled) and `metresPerDp` (the menu's scale). Config: none. Output: `shown` (discrete), `side` (discrete,
`left`, `right` or `null`), `clicked` (discrete, index or `null`), `phase` (discrete, list per button), `position`
(continuous, the menu panel's centre, or `null` while hidden). The case replays the sample's bundled recording
(`../sample/src/main/assets/recordings/hand-menu-poke.jsonl`).

The layout (`HandMenuLayout`, dp, origin top-left, y down): `ButtonDp = 96`, `GapDp = 8`, `PaddingDp = 12`, at most
`MaxButtons = 8` buttons; `columns(n) = n <= 4 ? 2 : 3`, `rows(n) = ceil(n / columns(n))`;
`width(n) = 2 * PaddingDp + columns * ButtonDp + (columns - 1) * GapDp`, `height(n)` likewise with rows (`2 * PaddingDp`
for no buttons). Button `i` is at column `i % columns`, row `i / columns`: left `PaddingDp + column * (ButtonDp +
GapDp)`, top `PaddingDp + row * (ButtonDp + GapDp)`, `ButtonDp` square. A dp rectangle maps to the panel's local frame
(`PanelMapping`) by `x_m = (x_dp - width / 2) * metresPerDp`, `y_m = (height / 2 - y_dp) * metresPerDp`.

The hand constraint (`HandConstraintSolver`), for a palm pose on `side`, the `eye` and a menu `wM` wide:

```
solve(palm, side, eye, wM):
  right   = normalize((palm.position - eye) x [0, 1, 0]);  if right == 0: right = [1, 0, 0]
  lateral = side == left ? right : -right
  centre  = palm.position + lateral * (palmHalfWidthM + gapM + wM / 2) + [0, raiseM, 0]
  return Pose(centre, lookRotation(centre - eye, up = [0, 1, 0]))     // -Z toward the menu, so +Z faces the eye
smooth(prev, next, dtMs, halfLifeMs):
  if prev == null or halfLifeMs <= 0: return next
  if dtMs <= 0: return prev
  k = 1 - 0.5 ^ (dtMs / halfLifeMs)
  return Pose(prev.position + (next.position - prev.position) * k, nlerp(prev.rotation, next.rotation, k))
nlerp(a, b, k): s = (a . b < 0) ? -1 : 1;  q = a + (b * s - a) * k;  return |q| < 1e-6 ? b : q / |q|
```

`lookRotation(forward, up)` is the rotation whose -Z is `normalize(forward)` and whose +Y is as close to `up` as it can
be (the axes `z = -forward`, `x = normalize(up x z)`, `y = z x x`, converted to a quaternion).

```
update(frame, n = min(buttonCount, MaxButtons)):
  up = palmUp.update(frame)                          // the palm-up subject's recognizer
  if not up.shown or up.palm == null or frame.head == null or n == 0:
      pose = null; poke.reset(); return hidden (shown false, side null, every button IDLE, no click, no pose)
  w = width(n); h = height(n)
  target = solve(up.palm, up.side, head.position, w * metresPerDp)
  dt = clamp(t - lastT, 0, 200); lastT = t           // lastT starts at 0 and is updated only on shown frames
  pose = smooth(pose, target, dt, smoothingHalfLifeMs)
  other = the hand on the other side
  tip = other != null and other.tracked (the flag) and it has INDEX_TIP ? pose.inverseTransformPoint(INDEX_TIP) : null
  result = poke.update(tip, PanelMapping(w, h, metresPerDp) of the layout's buttons, t)   // the poke subject's machine
  return shown true, side, pose, result.visuals, result.clicked
```

The engine also has the system-gesture options of its recognizer (`menuSides`, `pinchSuppressM`) and an optional far
select; the case uses neither.

### `far-pointer`

`FarPointer` (default config) on one hand and the frame's head, with one `FarTarget` built from the scene: `panel` and
`buttons` as for `poke` (no bounds), and optionally `pressSlopDeg` (the pointer's press slop in degrees, default 0).
Config: none. Output: `pinching` (discrete), `clicked` (discrete, `[target, button]` or `null`), `phase` (discrete,
list per button of the target). The `far-pointer-slip` cases drift the ray
off the pressed button while pinched, within and beyond a 1 degree slop.

The default `FarPointerConfig`: `maxDistanceM = 10`, `debounceMs = 250`, `pinch = PinchConfig()` and `ray =
HandRayConfig(pivotBaseX = 0.03, pivotGainX = 0.65, pivotMinX = 0.08, pivotMaxX = 0.15, pivotBaseY = -0.1, pivotGainY =
0.65, pivotMinY = -0.6, pivotMaxY = -0.2, pivotAheadM = 0.08, palmTowardHeadMax = 0.5, palmUpMax = 0.8,
smoothingHalfLifeMs = 10)`.

The hand ray (`HandRay`), raw:

```
compute(hand, head):                               // a ray or none
  none if hand == null or not hand.tracked            // the flag, not the shared Tracked definition
  origin = INDEX_PROXIMAL position, else PALM position, else none
  none if head == null
  if hand has PALM:                                  // the palm turned toward the user or up hides the ray
      normal = PALM.rotation.rotate([0, -1, 0])
      none if palmTowardHeadMax >= 0 and normal . (-head.forward) > palmTowardHeadMax
      none if palmUpMax >= 0 and normal . [0, 1, 0] > palmUpMax
  h = head.inverseTransformPoint(origin)
  y = clamp(pivotBaseY + min(pivotGainY * h.y, 0), pivotMinY, pivotMaxY)
  x = right hand: clamp(pivotBaseX + pivotGainX * h.x, pivotMinX, pivotMaxX)
      left hand:  clamp(-pivotBaseX + pivotGainX * h.x, -pivotMaxX, -pivotMinX)
  direction = normalize(origin - head.transformPoint([x, y, -pivotAheadM]));  none if zero
```

`head.forward` is the head pose's -Z. Smoothed, per update:

```
update(hand, head, t):
  raw = compute(hand, head);  if raw is none: forget origin and direction; return none
  if no previous origin or smoothingHalfLifeMs <= 0: origin = raw.origin; direction = raw.direction
  else: dt = clamp(t - lastT, 0, 200)
        keep = 0.5 ^ (dt / smoothingHalfLifeMs)       (computed in double, then to float)
        origin = raw.origin + (origin - raw.origin) * keep
        direction = normalize(raw.direction + (direction - raw.direction) * keep), or raw.direction if that is zero
  lastT = t;  return Ray(origin, direction)
```

The pointer, per update with `ray = handRay.update(hand, head, t)` and `pinching = pinch.update(hand)` (a
`PinchRecognizer` with `config.pinch`, fed every frame):

```
state: wasPinching = true (so a pinch held at the first update must be released first), pressed = null, lastClickT = null
if the targets' button lists differ from the last update's: pressed = null
if ray is none: pressed = null; wasPinching = pinching; return every button IDLE, no click
hit = hitTest(ray, targets, maxDistanceM)
on = (hit.target, hit.button) if hit has a button and that button is enabled, else null
started = pinching and not wasPinching;  released = not pinching and wasPinching;  wasPinching = pinching
if pressed != null:
    if on != pressed and not inSlop(ray, pressed): pressed = null      // the ray left: cancel, no click
    else if released: clicked = pressed; pressed = null; lastClickT = t
else if started and on != null and not (lastClickT != null and t - lastClickT < debounceMs): pressed = on
lit = pressed if pressed != null, else on
visuals: every button IDLE, except `lit`: PRESSED (proximity 1, depth 1) if pressed != null, else NEAR (proximity 1, depth 0)
clicked: on its target, also when nothing is lit

inSlop(ray, (i, b)):                                 // false when pressSlopDeg is 0
  local = the ray in target i's frame;  false unless local.origin.z > 0 and local.direction.z < 0
  d = -local.origin.z / local.direction.z;  false if d > maxDistanceM
  p = local.origin + local.direction * d
  m = |head.position - (ray.origin + ray.direction * d)| * tan(pressSlopDeg)    // with a hand; d without a head
  (p.x, p.y) within button b's rect grown by m on every side (edges included)

hitTest(ray, targets, maxDistanceM):                 // the nearest front-facing hit
  for each target i, in order:
      local = the ray in the target pose's frame (origin by inverseTransformPoint, direction by the inverse rotation)
      skip unless local.origin.z > 0 and local.direction.z < 0
      d = -local.origin.z / local.direction.z;  skip if d > maxDistanceM or (a hit was found and d >= its distance)
      p = local.origin + local.direction * d
      button = the first button whose rect contains (p.x, p.y), else null
      if button != null or target.bounds contains (p.x, p.y): best = (i, button, ray.origin + ray.direction * d, d)
```

### `object-manipulation`

`ObjectManipulator` (toolkit-solvers) on the frame: both hands and the head. The Godot plugin implements it since 0.3.
Config: the `ObjectManipulatorConfig` keys `nearGrabM = 0.03`, `nearHoverM = 0.08`, `farGrab = true`,
`farDistanceGain = 2`, `minFarDistanceM = 0.2`, `pinch` (a `PinchConfig` object) and `constraints` (a
`ManipulationConstraints` object: `allowMove`, `allowRotate`, `allowScale`, `keepUpright = false`, `minScale = 0.25`,
`maxScale = 4`); the hand ray uses the default `HandRayConfig` (as in `far-pointer`). Scene:

| Key | Meaning |
|---|---|
| `pose` | The object's start pose (millimetres and quaternion); its scale starts at 1 |
| `halfExtents` | The object's unscaled half size along its local x, y and z, millimetres |
| `constraints` | Optional: the `TransformConstraints` list set on `transformConstraints`, in order (not the config's `constraints`) |
| `bounds` | Optional: `true` sets a default `BoundsControl` with `visible = true` |
| `smoothing` | Optional: an object sets `ObjectManipulator.smoothing` to a `ManipulationSmoothing` with these overrides (`{}` for the defaults: `positionMinCutoffHz = 1`, `positionBeta = 10`, `rotationMinCutoffHz = 1`, `rotationBeta = 1.5`, `scaleMinCutoffHz = 1`, `scaleBeta = 3`, `derivativeCutoffHz = 1`, `trackingGraceMs = 150`). Absent: no smoothing |
| `rayPaddingDeg` | Optional: `ObjectManipulator.rayPaddingDeg`, degrees (default 0) |
| `farGrabGraceMs` | Optional: `ObjectManipulator.farGrabGraceMs`, milliseconds (default 200) |
| `farGrabGraceDeg` | Optional: `ObjectManipulator.farGrabGraceDeg`, degrees (default 5) |

Each entry of the scene's `constraints` is an object with one key, the Kotlin factory name, and its arguments:
`{"moveAxes":[x, y, z]}` (booleans; a fourth element `"local"` or `"world"` picks the space, default world),
`{"rotationAxes":[x, y, z]}`, `{"faceUser":{"yawOnly":true,"back":false}}` (both keys optional, these defaults),
`{"fixedDistance":{}}`, `{"fixedRotationToUser":{}}`, `{"fixedRotationToWorld":{}}` and
`{"onlyIn":{"phases":["TWO_HANDED"],"constraint":{...}}}`. An unknown name or key is an error.

Output: `phase` (discrete: `IDLE`, `NEAR`, `FAR`, `TWO_HANDED` or `HANDLE`), `position` (continuous, the object's centre),
`rotation` (continuous, the quaternion `[x, y, z, w]`) and `scale` (continuous), after each frame.

Per hand and frame, in the order left, right:

```
ray = handRay.update(hand, head, t);  pinching = pinch.update(hand)   // fed every frame, also when not tracked
justPinched = pinching and not wasPinching;  grip = pinch point turned like PALM (else WRIST), or none
holding and (not pinching or grip none): let go (a handle drag ends)
```

A grab starts only on `justPinched`, by a hand not holding, and not while a handle is dragged. It is tested against the
bounds before this frame (`OrientedBox` of the transform and `halfExtents * scale`), in this order:

1. visible bounds and no hand holding: a handle within `nearRadiusM = 0.03` of the grip (the nearest), else one the ray
   passes within `farRadiusM = 0.05` of (the nearest along the ray): drag it;
2. the grip within `nearGrabM` of the box (0 inside): `NEAR`;
3. `farGrab` and the ray enters the box (slab test; a ray starting inside hits at 0): `FAR`; also `FAR` when it misses
   but the far-grab grace holds (below).

Whenever the set of holding hands changes, the current transform and each holder's grip (and, for `FAR`, its ray and
the distance along it where it enters the box, else the projection of the centre on the ray, at least 0) become the new
start, and every scene constraint's `start` is called. The transform is then:

- a handle: corners scale about the centre by the ratio of the grab point's distances from it; edges turn about their
  axis by the angle the grab point swept round it (`BoundsControl.scaleDrag` and `rotateDrag`);
- two hands: `ManipulationMath.twoHands` (follow the midpoint, turn with the line between the hands, scale with its
  length, clamped);
- one near hand: `ManipulationMath.oneHandNear` (move with the grip, turn with the palm about the grip point);
- one far hand: `ManipulationMath.oneHandFar` with `farDistance` (`startDistance + gain * (|hand - eye| - |startHand -
  eye|)`, at least `minFarDistanceM`); while the ray is hidden the object holds still;

then, while a hand holds it, the scene constraints in list order (`ManipulationMath.applyConstraints`). The KDoc of each
function is the reference for its formula.

With `rayPaddingDeg` above 0, a ray that misses the box is tested again against the box grown by
`r = along * tan(rayPaddingDeg)` on every half extent, where `along` is the projection of the box centre on the ray
(no hit when it is not positive); this padded test decides far grabs (step 3 above) and hover. A far grab's start
distance is unchanged (where the ray enters the box, else the projection of the centre).

The far-grab grace: after each frame, a hand that holds nothing, has a ray and is not on a bounds handle (no handle
hit) records the frame's `t` as `lastOn` when the ray hits the box after this frame (the padded test above). At step 3,
a ray that misses still grabs (`FAR`) when `farGrabGraceMs > 0`, the hand has a `lastOn`, `0 <= t - lastOn <=
farGrabGraceMs`, and the ray hits the box grown as above by `max(rayPaddingDeg, 0) + max(farGrabGraceDeg, 0)` degrees.
The grab starts from the ray of this frame (start distance: the projection of the centre, as for a padded hit).

With `smoothing`, a holding hand whose grip is missing (untracked) keeps holding, with its last grip and ray and without
feeding its pinch or ray, while `t - lastSeen <= trackingGraceMs` (`lastSeen`: the last frame with a grip). After the
transform above, while a hand holds the object, a One-Euro filter runs on it (all in `float`; `alpha(dt, fc) = 1 / (1 + tau / dt)`
with `tau = 1 / (2 * pi * fc)`, and 0 for `fc <= 0`):

```
on the frame a grab starts: reset to the transform before this frame (speeds 0)
dt = (t - last) / 1000; if not reset yet or t - last > 250 ms: reset to the input and output it; if t <= last: output the state
ad = alpha(dt, derivativeCutoffHz)
v += ad * ((input.position - p) / dt - v)                   (per axis)
p += alpha(dt, positionMinCutoffHz + positionBeta * |v|) * (input.position - p)
d = |q . input.rotation| (at most 1), sign of the dot product kept
w += ad * (2 * acos(d) / dt - w)
q = normalise(q + (sign * input.rotation - q) * alpha(dt, rotationMinCutoffHz + rotationBeta * w))
u += ad * (|input.scale - s| / (dt * max(s, 1e-4)) - u)
s += alpha(dt, scaleMinCutoffHz + scaleBeta * u) * (input.scale - s)
```

The output is `(p, q, s)`, which is also the transform the next restart starts from. On release the object keeps it
(no jump to the unfiltered value) and the filter is cleared; setting the transform from code resets it there. The cases: `manip-near` (a near grab carried and turned), `manip-near-constrained`
(the same recording with `moveAxes` y locked and `faceUser`), `manip-far` (a far grab pulled closer), `manip-two-hands`
(two-handed scale and turn, then one hand carries on), `manip-handle` (a corner handle dragged out, `bounds: true`),
`manip-near-smoothed` and `manip-two-hands-smoothed` (the near and two-hands recordings with `smoothing: {}`) and
`manip-far-padded` (the far recording with the box 13 cm aside, so only 2 degrees of padding let the ray grab it;
smoothing on), `manip-far-drift` (a 10 cm box whose padding the ray is in while the fingers are open; the hand drifts
1.2 cm as they close, so the ray is off the box on the pinch's frame and only the grace grabs it; since 0.9.1 and
Godot plugin 0.5.1) `manip-far-drift-no-grace` (the same with `farGrabGraceMs` 0: nothing is grabbed), `manip-far-drift-short-grace`
(`farGrabGraceMs` 10, shorter than the 33 ms since the ray was last on the box: nothing) and
`manip-far-drift-narrow-grace` (`farGrabGraceDeg` 0: no wider than the padded box the ray has left: nothing). The existing
expected files did not change with the grace (on by default): in them every far pinch starts with the ray on the box.

## Adding or changing a case

1. Make the recording reproducibly (a test that scripts `SimulatedHandSource` on a virtual clock), or record real
   hands; commit the `.jsonl`.
2. Write the scenario line, then regenerate the expected file from the Kotlin implementation (see the Kotlin
   conformance test's KDoc for the command). The Kotlin cases are scripted in
   `toolkit-core/src/test/kotlin/com/datamesh/xr/toolkit/conformance/ConformanceCases.kt`; from the repository root,
   `./gradlew :toolkit-core:testDebugUnitTest --tests '*ConformanceTest*' -Pconformance.write=true` rewrites every
   recording and expected file, and the same command without the property verifies them.
3. Run both suites. Review the expected diff like code.

## Script cases

Five subjects read no hands: `input-modality`, `input-arbiter`, `anchor-arrow`, `beside-anchor` and `view-transition` (in `ui/`, see [view transition cases](#view-transition-cases)). Their scenario line has `"recording": null` and a
`script`: a list of steps, each with `t` (milliseconds, the time of the step). The expected file holds the scenario
line, then **one line per step**, in order, with `i` (the step index, 0-based) and `t` (the step's `t`) as for frames.
Every output key is discrete, except where a subject lists continuous ones (`anchor-arrow`, `beside-anchor`), which are compared within
`tolerance` as for frames. A runner reads the subject before anything else, so a script case whose subject it does
not implement is reported as skipped, like any other unknown subject; the spec version stays 1.

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"input-modality","config":{},
 "script":[{"t":0,"report":"HAND_POKE"},{"t":100,"report":"MOUSE"}],"tolerance":0.001}
```

Modality and side names are written as in Kotlin (`HAND_POKE`, `left`).

### `input-modality`

`InputModalityTracker` with `ModalityConfig` (`enabled` = every modality, `useHeadForGaze = true`, `holdMs = 800`) and
a clock that returns the current step's `t`. Config: `enabled` (a list of modality names), `useHeadForGaze`, `holdMs`.
Steps: `{"t":..,"report":"<modality>"}` or `{"t":..,"override":"<modality>"}` / `{"t":..,"override":null}`.
Output: `active` (the modality name, or `null`).

```
state: automatic = null, overridden = null, candidate = null, candidateSince
report(m, t):
  if m not in enabled: return
  if automatic == null: switch(m)
  else if m == automatic: candidate = null
  else if m != candidate: if holdMs == 0: switch(m) else: candidate = m; candidateSince = t
  else if t - candidateSince >= holdMs: switch(m)
switch(m): automatic = m; candidate = null
override(m): overridden = m
active = overridden ?: automatic
```

### `input-arbiter`

`InputArbiter` with owners compared by name. The frame for `frameFor` has both hands. Config: none. Steps (each with
`t`, which the arbiter does not use):

| Step | Call | `result` |
|---|---|---|
| `{"claim":{"side":"left","owner":"menu","priority":10,"distanceM":0.3,"engaged":false}}` | `claim` (`engaged` defaults to false) | the boolean it returns |
| `{"release":{"side":"left","owner":"menu"}}` | `release` | `null` |
| `{"frameFor":"menu"}` | `frameFor` on a frame with both hands | the hands that remain, a list of `left` / `right` |
| `{"reset":true}` | `reset` | `null` |

Output: `result`, and `left`, `right` (the owner of each hand after the step, or `null`).

```
claim(side, owner, priority, distanceM, engaged):
  wins = owner[side] == null or owner[side] == owner
         or (not engaged[side] and (priority > priority[side] or (priority == priority[side] and distanceM < distance[side])))
  if wins: owner[side] = owner; priority[side] = priority; distance[side] = distanceM; engaged[side] = engaged
  return wins
release(side, owner): if owner[side] == owner: owner[side] = null; engaged[side] = false
frameFor(owner, frame): drops each hand whose owner is set and is not `owner`
reset(): every owner null, engaged false
```

### `anchor-arrow`

The edge arrow and the highlight for an entity found by a locator ([anchor to an entity](../docs/entity-anchoring.md)):
`EntityIndicator` (a `DirectionalIndicator` fed from the fixes) and `EntityHighlight.of(style, fix)`. The Kotlin and
the Godot runners implement it. Config: the `DirectionalIndicatorConfig`
keys (`halfFovHorizontalDeg` 30, `halfFovVerticalDeg` 20, `hysteresisDeg` 3, `edgeInset` 0.1) and `highlight`
(`OUTLINE`, `GLOW` or `NONE`; `OUTLINE` by default).

Steps: `{"t":..,"head":{"yawDeg":..,"pitchDeg":..},"fix":{"position":[x,y,z],"confidence":"LOCKED"}}`, or `"fix":null`
when the locator has nothing. The head's eye is at `(0, 1.6, 0)`; its rotation is the yaw about +Y, then the pitch
about the head's +X (positive yaw turns left, positive pitch looks up). Positions are metres in the runtime's tracking
space with +Y up and -Z forward: ActivitySpace on Android XR, the `XROrigin3D`'s local space in Godot. A fix with
confidence `LOST` has no position that counts.

Output: `arrow` (the indicator's `outOfView`), `x`, `y`, `rotationDeg` (continuous; a hidden arrow gives `0`, `-1`,
`-90`) and `highlight` (`SOLID`, `DASHED` or `HIDDEN`).

```
update(head, fix):
  if fix == null or fix.confidence == LOST: indicator.reset(); arrow = hidden
  else: arrow = indicator.update(head, fix.position)            // DirectionalIndicator, unchanged
highlight = HIDDEN if style == NONE or fix == null or LOST, DASHED if APPROXIMATE, else SOLID
```

No case points an arrow exactly left: `+180` and `-180` degrees are one float sign apart.

### `beside-anchor`

A card beside an anchored entity ([a card beside it](../docs/entity-anchoring.md#a-card-beside-it)): `BesideAnchor`, a
new one for each step (no side memory), as the renderer's slot poses use it. The Kotlin and Godot runners implement it.
Config: the `BesideAnchorConfig` keys (`gapDeg` 2, `minDistanceM` 0.8, `maxDistanceM` 2.5, `maxYawFromGazeDeg`
27.5, `preferRight` true, `defaultExtentM` 0.3, `maxPitchFromGazeDeg` 90) and the limits keys `viewBudgetHDeg`,
`viewBudgetVDeg`, `fovHDeg`, `fovVDeg`. With `viewBudgetHDeg` given, `maxYawFromGazeDeg` is
`halfLimitDeg(fovHDeg, viewBudgetHDeg)`; with `viewBudgetVDeg`, `maxPitchFromGazeDeg` is
`halfLimitDeg(fovVDeg, viewBudgetVDeg)`; an absent `fovHDeg` or `fovVDeg` is a field of view the device does not give.

Steps: `{"t":..,"head":{"yawDeg":..,"pitchDeg":..},"fix":{"position":[x,y,z],"extent":[x,y,z],"confidence":"LOCKED"},
"card":{"widthM":..,"heightM":..}}`, or `"fix":null`. The head is that of `anchor-arrow`. `extent` may be absent
(`defaultExtentM` on each axis).

Output: `placed` (a pose came back), `x`, `y`, `z` (continuous: the card's centre, metres; `0` when not placed),
`onRight` and `fallbackToRow` (placed, and `fits` is false: the renderer puts the card in the row).

```
halfLimitDeg(fov, budget) = fov != null ? fov / 2 - 1 : budget / 2          // FOV_EDGE_MARGIN_DEG = 1
update(head, fix, w, h):
  if fix == null or not found: placed = false, fits = true
  eye = head.position; c = fix.position; e = fix.extent or defaultExtentM on each axis
  flat = (c.x - eye.x, 0, c.z - eye.z); away = normalize(flat) (FORWARD when shorter than MIN_M = 0.1 mm); across = (-away.z, 0, away.x)
  halfW, halfD = half the box's span along across, away
  alpha = atan2(halfW, max(|flat| - halfD, MIN_M))                         // the entity's half width
  distance = clamp(|c - eye|, minDistanceM, maxDistanceM)
  pitch = atan2(c.y - eye.y, max(|flat|, MIN_M))
  beta = atan2(w / 2, distance * cos(pitch))                                // the card's half width
  heading = yaw of away; gaze = yaw of head.forward (heading when it is vertical)
  step = alpha + gapDeg + beta
  outer(right) = |wrap(heading -/+ step - gaze)| + beta                     // right: heading - step
  side = preferRight; if outer(side) > maxYaw and outer(!side) <= maxYaw: side = !side
  f = head.forward; outerV = |pitch - atan2(f.y, hypot(f.x, f.z))| + atan2(h / 2, distance)
  fits = outer(side) <= maxYaw and outerV <= maxPitch
  pose: at eye + direction(yaw of the side, pitch) * distance, facing the eye about +Y
```

The renderer puts a card that fits on neither side (`fallbackToRow`) in the `below` band as a `below` card, with the
keep-out applied, and a card whose entity is not found (`placed` false) the same way.

## UI description cases

`ui/` holds the parse cases of the [UI description format](../docs/spec/ui.md), subject `ui-parse`. They read no hands:
the input is a description. The files are in their own directory, so the hand runners above never list them; a runner
that lists `ui/` and does not implement `ui-parse` reports each case as skipped. The spec version stays 1.

| File | Content |
|---|---|
| `ui/<case>.json` | The input: a description, valid or not (some are not even JSON) |
| `ui/<case>.expected.jsonl` | The `ui-parse` case of that input: the scenario (first line), the result (second line), then one line per issue |
| `ui/<case>.<suffix>.expected.jsonl` | Cases of other subjects on the same input (for example the validator's [`ui-validate`](#ui-validation-cases), with a suffix that names its profiles). A runner reads every expected file's subject first and skips the subjects it does not implement |

The scenario line names the input relative to the expected file, or gives it as bytes in hexadecimal (`inputHex`) for
input that is not UTF-8 text:

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-parse","input":"pump-overview.json"}
```

The result line is `{"ok":true,"canonical":{...}}`, the [canonical form](../docs/spec/ui.md#canonical-form) of the
parsed description as a JSON object, or `{"ok":false}`. Each issue line is
`{"severity":"error","code":"limit.text","path":"root.children[0].text"}`, in the order the spec sorts issues.

A runner reads the input as bytes, parses it, and compares by value (key order does not matter): the result line,
including the canonical object, and the issue lines, in order. Messages, lines and columns are not compared. The cases
cover each issue code at least once, the pump example's three views, every core node, kit nodes and fallbacks, a newer
minor version, the limits, and malformed JSON and UTF-8.

From the repository root, `./gradlew :toolkit-spec:test --tests '*UiConformanceTest*' -Pconformance.write=true`
rewrites every expected file from the inputs (the byte cases are listed in that test), and the same command without
the property verifies them.

## UI validation cases

`ui/<input>.<suffix>.expected.jsonl` files with the subject `ui-validate` are the [validator](../docs/spec/validation.md)'s
cases. The suffix names the profiles and what the case checks. They share the inputs of the parse cases. The scenario
line holds everything the validator needs, so a runner needs no other data:

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-validate","input":"pump-record.json",
 "rules":"IndustrialGlasses@1","device":{"id":"glasses-stub","kind":"optical-see-through","viewBudgetHDeg":55},
 "actions":{"record.submit":"hold","view.overview":"none"},"names":{"record.submit":"Submit record"},"data":["pump-b.temp"],
 "kits":[],"audit":true,"lightFills":false}
```

| Key | Value |
|---|---|
| `input` | The description, relative to the expected file |
| `rules` | A built-in rule profile's name, or a custom profile as a JSON object (its `extends` names a built-in one) |
| `device` | `null` (the rule profile alone), or an inline device: `id`, `kind` (`optical-see-through`, `video-passthrough` or `opaque-vr`) and any of `viewBudgetHDeg`, `viewBudgetVDeg`, `minTargetDeg`, `minTargetGapDeg`, `minTextArcmin`, `minStrokeArcmin`, `nearReachM`, `fontScale`, `fullSpaceScale`, `fovHDeg`, `fovVDeg` (numbers) and `panelDistanceM` (`[min, max]`). Values the device leaves out are unknown |
| `actions` | The registered actions and their levels (`none`, `confirm`, `hold`) |
| `names` | Optional: the wearer-facing names registered for them, by action ID ([names](../docs/render.md#names)). Absent means none: a button that needs a confirmation is then a `V-ACT-004` finding, and no button is sized with a name |
| `data` | The data IDs the data source has |
| `kits` | The installed kits, `<kit>/<major>.<minor>` |
| `audit` | Whether an audit sink is configured |
| `lightFills` | Whether the theme draws light fills |
| `sceneEntities` | Optional: whether the app's scene has entities (`V-ANCHOR-001`). Absent means false; the writer writes it only when true |

A runner builds the device, intersects the profiles (`LayoutLimits.of`) and validates the input's bytes. The result line
is `{"ok":true}` or `{"ok":false}`, or `{"ok":false,"incompatible":true}` when the intersection is empty (then no
findings follow). Each finding line is `{"severity":"error","rule":"V-ACT-003","path":"root.children[3].children[0].action"}`,
in the validator's order. Lines are compared by value; messages and the hash are not compared.

The cases cover every rule at least once failing and the rules' passing counterparts, the pump example's views
under the first two built-in profiles, a custom profile, `MixedRealityGame` set apart from the other two (a `world` card
passes, a full-view panel in the `world` slot, a fifth card and a card reaching into the keep-out are refused) with the
game example's HUD (`game-hud`) under it and `ImmersiveVR`, `ImmersiveVR` on an optical see-through device (a full-view panel is
refused, other views pass), empty intersections, and the pump views on an XREAL Aura-like device whose vertical field
of view shortens the `below` band (the earlier, taller overview, `pump-overview-tall`, is refused there, and so is a tall
`beside-anchor` card, `validate-beside-tall`, which goes in that band when its entity is lost; the `gauge-beside` card fits),
and `V-ANCHOR-001` (the record card without an anchor, `pump-record-unanchored`, in a scene with entities under each
built-in profile, the anchored record card, the same without `sceneEntities`, and a custom profile that turns it off). From the repository root,
`./gradlew :toolkit-spec:test --tests '*UiValidateConformanceTest*' -Pconformance.write=true` rewrites them from the
cases listed in that test, and the same command without the property verifies them.

## UI placement cases

`ui/<input>.place-<suffix>.expected.jsonl` files with the subject `ui-place` are the [slot poses](../docs/render.md#slot-poses)
of `XrUiPlacement`: where each card of a view goes. They share the inputs of the parse cases. The scenario line:

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-place","input":"gauge-beside.json",
 "rules":"IndustrialGlasses@1","device":"xreal-aura","head":[0,1600,0,0,0,0,1],
 "entities":{"gauge-7":{"pose":[0,1200,-2500,0,0,0,1],"extentM":[0.2,0.2,0.2],"confidence":"LOCKED"}},
 "config":{},"tolerance":0.001}
```

| Key | Value |
|---|---|
| `input` | The description, relative to the expected file |
| `rules` | A built-in rule profile's name |
| `device` | A built-in device profile's ID (`xreal-aura`, ...), an inline device as in `ui-validate`, or `null` |
| `head` | The head pose, as a scene pose: millimetres, then the rotation quaternion |
| `entities` | The entities' fixes by entity ID (an anchor's `entity` without the `entity:` prefix): `pose` (a scene pose, or `null`), `extentM` (`[x, y, z]` metres, or `null`) and `confidence` (`LOCKED`, `APPROXIMATE`, `LOST`). An entity not listed has no fix |
| `config` | Overrides of `XrUiPlacementConfig` by property name: `distanceM`, `worldDistanceM`, `withinReach`, `anchorGapDeg`, `rowTopDeg`, `reference` (`HEADING` or `ANCHORED_ENTITY`) |
| `actions`, `names` | Optional, as in `ui-validate`: the registered actions and their names. A button that needs a confirmation and has a name is sized with the name beside it. Absent means no action is registered (every button drawn disabled, without a name) |
| `tolerance` | Absolute tolerance for numbers |

A runner intersects the profiles, parses the input, places it (the profile's default slot, no other host settings) and
writes a summary line, `{"reference":"ANCHORED_ENTITY","spanHDeg":27.3,"spanVDeg":26.55,"inBudget":true,"clearOfKeepOut":true,"cards":2,"notes":0}`,
then one line per card in document order with its `i`, `slot`, `anchor`, `widthDp`, `heightDp`, `placed`, `position`
(metres) and `rotation`, `distanceM`, `metresPerDp`, `widthM`, `heightM`, `leftDeg`, `rightDeg`, `topDeg`, `bottomDeg`,
`nearestToCentreDeg`, `clearOfKeepOut` and `inRowInstead`; the summary line also has the number of `notes`. A card without a pose (`hand`, or `world` where the limits refuse it) has
`null` for its pose, its angles and its nearest angle. Every number is compared within `tolerance`; strings, booleans and
`null` must be equal. The writer refuses a case whose span is within 1e-4 degrees of the view budget's threshold or
whose row card is within 1e-4 degrees of the keep-out's (the margin guard above); a beside-anchor card's choice of side
is not guarded, so its cases put the entity well inside or well outside the budget.

The cases cover the pump views on the XREAL Aura and on the other built-in profiles, a turned and a tilted head, the
config's switches, every slot and node, `world` cards where `ImmersiveVR` allows them, anchored entities (the row on the
line of sight to the entity or on the heading, a card beside its entity, on its left near the edge of the view, a row
that moves aside for an entity in the band, a card that fits on neither side and goes in the row, a card whose entity
has no fix or a lost one and goes in the row the same way, lost fixes). From the repository root,
`./gradlew :toolkit-render:testDebugUnitTest --tests '*UiPlaceConformanceTest*' -Pconformance.write=true` rewrites
them, and the same command without the property verifies them.


## UI probe cases

`ui/<input>.probe-<suffix>.expected.jsonl` files with the subject `ui-probe` are the card checks of the geometry probe
([pre-display checks](../docs/render.md#pre-display-checks)): the cards placed as `ui-place` places them, against the
field of view and the central keep-out. The scenario line:

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-probe","input":"pump-overview.json",
 "rules":"IndustrialGlasses@1","device":"xreal-aura","head":[0,1600,0,0,0,0,1],"belowTopDeg":4,
 "reference":"ANCHORED_ENTITY","entities":{}}
```

| Key | Value |
|---|---|
| `input`, `rules`, `device`, `head`, `entities` | As in the [UI placement cases](#ui-placement-cases) |
| `belowTopDeg` | Where the top of the `below` and `dock` row is, degrees below the line of sight (`XrUiProbeConfig.belowTopDeg`), or `null` for where `XrUiPlacement` puts it |
| `reference` | The centre of view of the row: `ANCHORED_ENTITY` or `HEADING` |
| `cover` | Optional: `true` makes `entities` the probe's scene (`XrUiProbeScene`, with `head` as its head) and adds the cover check below. Absent means false; the writer writes it only when true |

A runner places the input with the profile's default slot, the head, the fixes, `belowTopDeg` as the placement's
`rowTopDeg` and the reference, and checks each card in view:

- **Field of view known** (the device has both `fovHDeg` and `fovVDeg`): each card's corners, seen from the centre of
  view (the line of sight to the anchored entity with `ANCHORED_ENTITY` and a fix, the head otherwise), as yaw and
  pitch; a card whose largest yaw is more than 0.05 degrees past half `fovHDeg`, or whose largest pitch is past half
  `fovVDeg`, is a `probe.fov` issue at the card's path.
- **Field of view unknown**: the note `fov unknown, used view budget`; a card whose `leftDeg` or `rightDeg` is more
  than 0.05 degrees past half the horizontal budget times 1.01 (the bulge of a tilted card) is a `probe.fov` issue at
  its path; when the highest `topDeg` minus the lowest `bottomDeg` is more than 0.05 degrees over the vertical budget,
  one `probe.fov` issue at `root`.
- **Keep-out**: a `below` or `dock` card, or a `beside-anchor` card put in the row, whose face comes nearer the
  centre of view's line of sight than the central keep-out less 0.05 degrees (0 when the line meets the face,
  otherwise the nearest of 33 points along each edge) is a `probe.keep-out` issue at its path.

- **Cover** (only with `cover`): seen from the same centre of view, as yaw `atan2(x, -z)` and pitch
  `atan2(y, hypot(x, z))` of points in its frame, each card in view (its four corners, from the card's pose,
  `widthM` and `heightM`) against each entity, by entity ID in UTF-16 code unit order. An entity whose fix is lost is
  the note `entity <id> lost: not checked`; one without `extentM` is a 0.3 m cube, with the note
  `entity <id>: no extent, 0.3 m assumed`; one whose box (the extent along the pose's axes) holds the eye is the note
  `entity <id>: the eye is inside its box: not checked`; one with no corner in front of the centre of view (`z < 0`)
  is skipped. Otherwise the entity's box is the yaw and pitch extent of its corners in front, widened on every side
  by 1 degree (`LOCKED`) or 1.5 (`APPROXIMATE`); when that is wider than the horizontal view budget, the note
  `entity <id>: wider than the view budget: not checked`. A card whose box overlaps an entity's by more than 0.05
  degrees across and up and down is a `probe.cover` warning at the card's path, cards in document order and entities
  in ID order for each. When the view has a `world` card, the note `world cards: cover not checked` follows the
  entities' notes.

The issues come in that order (field of view, then keep-out, then cover, cards in document order), at the levels the
rule profile gives `V-LAYOUT-001` and `V-LAYOUT-002` (none when a rule is off); `probe.cover` is always a warning.
Without `cover` the probe has no scene and notes `no scene: cover not checked`; the summary line leaves that note
out, so a case without `cover` reads as it did before the cover check. A card's path is `root`, `root.children[i]`,
or `root.children[i].fallback` for a node that is not a card (it is a card of `max(120, w + 48)` by `h + 48` dp).
The expected file holds a summary line, `{"ok":false,"issues":1,"notes":[]}` (`ok`: no issue is an error), then one
line per issue, `{"severity":"error","code":"probe.keep-out","path":"root"}`, compared by value. Messages are not
compared. Kotlin's probe also checks each control and runs the input engines; those results are not in these cases.
The writer refuses a case whose decision sits within 1e-3 degrees of its threshold; with `cover`, also a card and
entity whose smaller overlap is within 1e-3 degrees of 0.05, an entity whose widened width is within 1e-3 degrees of
the budget, a corner within 1e-4 m of the eye's plane, or an eye within 1e-3 m of a box. The cover cases use the pump
example's pumps (made-up layouts 3, 4.5 and 5 m ahead of a level eye), the earlier `beside-anchor` details card
(`pump-details-beside`, on the Meta Quest 3, where it fits beside pump B and reaches pump C), a locked and an
approximate fix at the same place, a near `beside-anchor` card that is not taken to cover its own entity, and a case
of notes only. From the repository root,
`./gradlew :toolkit-render:testDebugUnitTest --tests '*UiProbeConformanceTest*' -Pconformance.write=true` rewrites
them, and the same command without the property verifies them.

## View transition cases

`ui/view-transition-*.expected.jsonl` are script cases (as [above](#script-cases): `"recording": null`, a `script`,
one line per step) of the subject `view-transition`: how a new view replaces the shown one while a hand is on it
([switching views](../docs/render.md#switching-views)). They live in `ui/` because their steps submit the
descriptions there. The Kotlin and the Godot runners implement the subject.

```json
{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"view-transition","config":{},
 "script":[{"t":0,"submit":"pump-record.json"},{"t":500,"press":{"side":"right","node":"action:record.submit"}},
 {"t":600,"submit":"pump-note.json"},{"t":1200,"release":{"side":"right"}}],"tolerance":0.001}
```

Config: `deferMaxMs` (2000), `fadeMs` (200), `maxJumpDeg` (2) of `XrUiViewTransitionConfig`, and `armDelayMs` (250) of
the view's engines. Steps (each with `t`, milliseconds):

| Step | What happens |
|---|---|
| `{"t":..,"submit":"<input>"}` | The description at `<input>` (relative to `ui/`) is submitted, its cards without a slot `below` |
| `{"t":..,"press":{"side":"right","node":"<node ID>"}}` | The hand presses a node of the shown view: the view's engine claims it, engaged |
| `{"t":..,"release":{"side":"right"}}` | The hand lets go: its owner releases it, and the node it pressed is the click candidate |
| `{"t":..}` | A frame: time passes |

Node IDs are those of [node IDs](../docs/render.md#node-ids). The arbiter is the `input-arbiter` subject's, with one
owner per view shown (the same description shown again is a new owner).

```
show(doc):   owner = new owner for doc; transition.own(owner); nodes = nodeIds(doc); gate = new arm gate
             for each side still held: arbiter.claim(side, owner, 0, 0, engaged = true)
step(s):
  candidate = null
  submit:  if transition.submit(doc) (nothing shown yet): show(doc) else pending = doc
  press:   arbiter.claim(side, owner, 0, 0, engaged = true); held[side] = node
  release: candidate = held[side]; held[side] = null; arbiter.release(side, arbiter.owner(side))
  if transition.update(t): show(pending)
  fired = gate.pass(t, any side held) and candidate in nodes ? candidate : null

transition.update(t):                       // busy = a hand has an owner in the arbiter
  if no view is pending: return false
  if pendingSince is unset: pendingSince = t
  if busy and t - pendingSince < deferMaxMs: return false
  release every owner the shown view registered, from both hands; forget them
  retained = ids(pending) ∩ ids(shown); forced = busy; shownAt = t; fades = fadeMs > 0
  shown = pending; pending = null; pendingSince unset; return true
transition.submit(doc): nothing shown or pending ? show it at once (no fade, retained empty) : pending = doc
fade(t) = fades ? clamp((t - shownAt) / fadeMs, 0, 1) : 1

gate.pass(t, holding, armDelayMs):         // XrUiTargetEngines' arm delay
  if armed: return true
  if first is unset: first = t
  if t - first >= armDelayMs and not holding: armed = true      // from the next step on
  return false
```

Output: `shown`, `pending` (view IDs or `null`), `forced`, `armed`, `fired` (a node ID or `null`), `left`, `right` (the
view ID of each hand's owner, or `null`), `retained` (the sorted list), all discrete, and `fade` (continuous). The
cases: a pinch held while a new view arrives and released before `deferMaxMs`; one held past it; the same description
again under the hand, with its button under the pinch (a shorter wait, fade and arm delay by config); and the other
hand busy. In every one the release fires nothing, and a fresh press afterwards does. From the repository root,
`./gradlew :toolkit-render:testDebugUnitTest --tests '*ViewTransitionConformanceTest*' -Pconformance.write=true`
rewrites them; without the property the test verifies them.
