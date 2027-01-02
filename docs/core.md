# toolkit-core

Hand input, the shared interaction state, device detection and the vector maths everything else builds on. Packages
`com.datamesh.xr.toolkit.input`, `com.datamesh.xr.toolkit.interaction`, `com.datamesh.xr.toolkit.device` and
`com.datamesh.xr.toolkit.math`.

## Frames and conventions

- Poses are in **ActivitySpace**: metres, right-handed, +Y up, -Z ahead.
- Joint axes follow OpenXR `XR_EXT_hand_tracking` (what ARCore for Jetpack XR reports). +Z points from the fingertip
  back toward the wrist, and +Y points out of the back of the hand. So the palm normal is -Y of `HandJoint.PALM`.
- `HandsFrame.timeMs` is a monotonic clock. Time-based recognizers (dwell, grace, debounce) run on it, so tests can
  drive them with virtual time.
- `HeadTrackingSource.headTracked` says whether the latest frame's `head` is the device's current tracked pose
  (`HandSource.isHeadTracked()`: true for a source that cannot tell). While tracking is lost `ArCoreHandSource` keeps
  the last pose known and says it is not tracked: do not place content from it (`XrUiHeadLatch` waits for tracked
  frames).

## Hand sources

| Type | Use |
|---|---|
| `HandSource` | The interface: `frames: StateFlow<HandsFrame>`, `availability: StateFlow<HandAvailability>`, `start(scope)`, `stop()` |
| `ArCoreHandSource(session, hasPermission, tickMs = 16)` | On a device. It enables hand tracking in the session config (keeping your other settings), samples both hands and the head, and logs under `XrToolkitHands` |
| `ArCoreHandSource.enableDeviceTracking(session)` (0.9) | Turns device tracking on (other settings kept). Without it `HandsFrame.head` is null and the palm-up menu and head-relative solvers do nothing ([gotcha](android-xr-gotchas.md#no-head-pose-without-device-tracking)) |
| `NoHandSource` | No hand tracking. It reports `UNSUPPORTED` once started |
| `SimulatedHandSource` | In `toolkit-sim`, for the emulator and tests |

Your app requests the hand-tracking permission (`android.permission.HAND_TRACKING`) and passes `hasPermission`.

## Recognizers

Every threshold is in a public config data class, so you can tune it on your device without forking.

| Recognizer | Config (defaults) | Result |
|---|---|---|
| `PalmUpRecognizer` | `PalmUpConfig(facingAngleDeg = 45, hideAngleDeg = 60, openDistanceM = 0.07, dwellMs = 300, graceMs = 500)`; properties `sides` (both hands) and `pinchSuppressM` (0, off), see [system gestures](commands.md#system-gestures) | `PalmUpState(shown, side, palm)` |
| `FourFingerPalmUpRecognizer` (both hands) | `FourFingerPalmUpConfig(extendedMin = 0.85, extendedKeep = 0.75, togetherM = 0.05, togetherKeepM = 0.065, palmUpMaxDeg = 45, palmUpKeepDeg = 60, maxUpDeg = 35, maxDownDeg = 40, maxFromHeadingDeg = 60, minAheadM = 0.2, pinchM = 0.03, startMs = 200, releaseMs = 300)`; `update(frame, blocked)`, see [four fingers forward, palm up](commands.md#four-fingers-forward-palm-up) | `Boolean` (`active`, `side`) |
| `PinchRecognizer` (one per hand) | `PinchConfig(pinchM = 0.02, releaseM = 0.035)`; optional `AdaptivePinchRelease(openM = 0.015, minAboveStartM = 0.003)` (second constructor, off by default) | `Boolean` |
| `PokeStateMachine` (one per panel) | `PokeConfig(nearDistanceM = 0.05, startPushM = 0, pressTravelM = 0.012, pressThreshold = 0.6, releaseThreshold = 0.3, debounceMs = 250)` | `PokeResult(visuals, clicked)` |
| `HandRay` (one per hand) | `HandRayConfig(pivot* = MRTK3's dynamic shoulder pivot, palmTowardHeadMax = 0.5, palmUpMax = 0.8, smoothingHalfLifeMs = 10)` | `Ray3?` from the index knuckle |
| `FarPointer` (one per hand) | `FarPointerConfig(maxDistanceM = 10, debounceMs = 250, ray, pinch)` | `FarPointerResult(targets: List<PokeResult>, ray, hit, pinching)` |
| `HeadGazeDwell` ([dwell](dwell.md)) | `DwellConfig(dwellMs = 1000, cooldownMs = 500, graceMs = 150, hitRadiusM = 0.01, maxDistanceM = 10)` | `DwellResult(targets: List<PokeResult>, ray, hit, dwelling, progress)` |
| `EyeGaze` ([eye gaze](dwell.md#eye-gaze)) | an `EyeGazeSource` (your implementation; `available`, `gaze()`) | `Ray3?`: `EyeGaze.pick(source, head)` falls back to head gaze |

`PokeStateMachine` works in a panel's local frame (origin at the centre, +Z out of the face). It presses from the front
only, clicks on release, and cancels when the fingertip slides off or is lost. `PanelMapping` converts a Compose dp
layout into that frame.

```kotlin
val poke = PokeStateMachine()
val buttons = PanelMapping(widthDp, heightDp, metresPerDp).buttons(rects) { i -> enabled[i] }
val result = poke.update(tip = panelPose.inverseTransformPoint(indexTip), buttons = buttons, timeMs = frame.timeMs)
result.clicked?.let(::run)
```

## Far pointing

`HandRay` and `FarPointer` select the toolkit's own targets (`FarTarget(pose, buttons, bounds)`) with a hand ray and
a pinch. Hover gives NEAR, a pinch PRESSED, and the release clicks. The result is the same `PokeResult` that poke
gives, so components need no change. Panels shown by the system already get the system's ray and pinch, so do not
register those. See [far-interaction.md](far-interaction.md) for the boundary and the full semantics.

```kotlin
val pointer = FarPointer()
val result = pointer.update(frame.right, frame.head, listOf(FarTarget(panelPose, buttons, bounds)), frame.timeMs)
result.clicked?.let { (target, button) -> run(target, button) }
```

## Pinch-drag stick, tracking grace and poke-or-pinch

These interactions were extracted from an internal DataMesh Godot app. The Godot plugin's C# core implements them too,
and both follow the exact rules in [conformance/README.md](../conformance/README.md) (spec 1); shared fixtures check
that they agree frame by frame. All three are opt-in: the existing recognizers and engines are unchanged.

| Type | Config (defaults) | Result |
|---|---|---|
| `PinchDragStick` (one per hand) | `PinchDragStickConfig(pinch, adaptive = null, travelM = 0.06, deadZoneM = 0.008, crossConeY = 0, crossConeX = 0, smoothingHz = 6, smoothingSpeedGain = 30, openingFreezeSpeed = 0.08, openingFreezeMs = 120, lostGraceMs = 300)` | `StickState(active, anchor, offset, axes)` |
| `TrackingGrace` (one per hand) | `graceMs = 300` | `Boolean`: tracked, or lost for at most `graceMs` |
| `PokeOrPinchButtons` (one per panel) | `PokeConfig()` and `NearPinchConfig(pinch, aimMarginM = 0.02, aimDepthM = 0.06, aimGraceMs = 200)` | `PokeOrPinchResult(visuals, clicked, pressed, aimed)` |

**Pinch-drag stick.** A virtual joystick: pinch to set its centre (`anchor`) at the pinch point, drag the pinched hand
for `axes` of -1..1 per direction, release to recentre. Each axis is 0 within `deadZoneM` and full at `travelM`. The
drag is smoothed, following faster when the hand moves fast. Fingers opening quickly (a release starting) freeze it for
up to `openingFreezeMs`, so letting go does not kick the stick. The cross cones suppress one axis while the hand moves
mostly along the other (`crossConeY = 0.3` keeps a sideways drag from also moving up). A tracking loss of up to
`lostGraceMs` keeps the stick (axes 0 meanwhile); a longer one releases it, and a new stick then needs a new pinch.
The axes are measured in the frame you pass, for example the head turned level, so "right" is the user's right.

People easily drag further than `travelM`, and then have to bring the hand all the way back before the stick reacts. Set
`stick.followHand = true` to let the centre trail the hand at full deflection: moving back eases the axis at once, and it
changes sign only once the hand is back past the pinch start. Draw the stick at `anchor + stick.center`. It is off by
default, since it changes how a stick feels: use it for controls held at full deflection (flying, driving).

```kotlin
val stick = PinchDragStick(PinchDragStickConfig(crossConeY = 0.3f))
// Every frame:
val s = stick.update(frame.right, frame.timeMs, Pose3(rotation = headYaw))
if (s.active) move(s.axes.x, s.axes.y)
// When the app pauses:
stick.release()
```

**Tracking grace.** `TrackingGrace.update(tracked, timeMs)` keeps answering "tracked" for `graceMs` after the hand
was last seen, for gestures of your own that should survive a short dropout.

**Poke or pinch.** `PokeOrPinchButtons` presses a panel's buttons with a fingertip poke (exactly `PokeStateMachine`)
or with a pinch made at a button: the fingertip or pinch point within `aimMarginM` of a button and `aimDepthM` of the
face aims at it (`aimed`), a pinch presses it and the release clicks. A pinch that starts within `aimGraceMs` of the
last aim still counts, as the pinch point often slides off a small button while the fingers close.

```kotlin
val buttons = PokeOrPinchButtons()
val r = buttons.update(frame.right, panelPose, pokeButtons, frame.timeMs)
r.clicked?.let(::run)  // r.visuals as for poke
```

**Adaptive pinch release.** `PinchRecognizer(config, AdaptivePinchRelease())` ends a pinch when the fingers open by
`openM` from the closest they came (kept between `pinchM + minAboveStartM` and `releaseM`), so a light pinch releases
sooner. Off by default; compare it with the plain hysteresis on your device first.

## Interaction state

`InteractionState` is one state for every interactive control, whatever drives it (poke, hand ray, gaze dwell, voice,
touch): who hovers and selects it, pressed, toggled, disabled, selectedness and proximity. It converts to and from
`PressVisual` without loss. `InteractionRegistry` merges what several sources report about an app's own controls. See
[interaction-state.md](interaction-state.md).

## Recording and replay

`HandRecorder` records any `HandSource` into a `HandRecording`, a line-per-frame text format (JSON Lines, millimetres
and quaternions). `RecordedHandSource` plays it back as a `HandSource` on an injectable clock, with loop and speed;
tests can also walk `HandRecording.frames` directly. Package `com.datamesh.xr.toolkit.input.recording`. See
[recording.md](recording.md) for the format, test usage and the adb commands.

```kotlin
val recording = HandRecording.parse(file.readText())
val clicks = recording.frames.mapNotNull { engine.update(it, count, enabled, metresPerDp).clicked }
```

## Hand shapes

`HandShape` holds per-finger curls (0 straight, 1 a fist) and a pinch amount, with `OPEN`, `POINTING`, `AIMING` and
`PINCHING` presets. `HandShapeModel.joints(side, palm, shape)` turns a shape and a PALM pose into the 26 joints of a
plausible adult hand (OpenXR axes; the left hand mirrors the right). It is pure Kotlin. The simulator's hands and the
hand coach ([hand-coach.md](hand-coach.md)) both use it.

## Device detection

`DeviceProfiles.detect(activity, session)` picks the [device profile](spec/device-profiles.md) for the device the app
runs on and returns a `DetectedDevice`: the profile (null off Android XR), how it was matched (`DeviceMatch`) and the
evidence, to log or show in a diagnostics readout. `DeviceProfiles.override` forces a profile. The order, and what the
Jetpack XR runtime is asked, are in [Detection](spec/device-profiles.md#detection). `DeviceProfiles.resolve(signals)`
is the pure decision, for tests.

## Entity locators

`EntityLocator` (package `com.datamesh.xr.toolkit.entity`, 0.12 preview) is how an app or a connector tells the toolkit
where an entity is: `locate(entity)` is a `Flow<EntityFix>` (pose in ActivitySpace, rough extent, `FixConfidence`
`LOCKED` / `APPROXIMATE` / `LOST`, time). `FixedPoseLocator` holds fixes you set. Recognition is not in the toolkit. See
[anchor to an entity](entity-anchoring.md).

## Context inputs

`GazeTargetSource`, `RecognisedPartSource` and `TaskStepSource` (package `com.datamesh.xr.toolkit.context`, 0.12
preview) carry the wearer's context to the rest of an app: the entity looked at, a recogniser's `PartGuess` (an opaque
part ID and the source's own score) and the current task step, each as a `StateFlow`. The toolkit ships a settable
source for each, `HeadGazeTargetSource` (the entity the head points at, from a `FarHit` and `FarHit.entityIn`, held
for `DwellConfig.graceMs` so it does not flicker; approximate), and no recognition. See
[context inputs](context-inputs.md).

## Maths

`Vec3`, `Quat` (including `lookRotation`, `axisAngle` and `fromAxes`), `Pose3` (`transformPoint`,
`inverseTransformPoint`, `compose`, `inverse`), `Ray3` and `RectDp`. These are small and allocation-light, with no dependency
on the XR libraries.
