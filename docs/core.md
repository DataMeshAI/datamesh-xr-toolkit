# toolkit-core

Hand input, the shared interaction state and the vector maths everything else builds on. Packages
`com.datamesh.xr.toolkit.input`, `com.datamesh.xr.toolkit.interaction` and `com.datamesh.xr.toolkit.math`.

## Frames and conventions

- Poses are in **ActivitySpace**: metres, right-handed, +Y up, -Z ahead.
- Joint axes follow OpenXR `XR_EXT_hand_tracking` (what ARCore for Jetpack XR reports). +Z points from the fingertip
  back toward the wrist, and +Y points out of the back of the hand. So the palm normal is -Y of `HandJoint.PALM`.
- `HandsFrame.timeMs` is a monotonic clock. Time-based recognizers (dwell, grace, debounce) run on it, so tests can
  drive them with virtual time.

## Hand sources

| Type | Use |
|---|---|
| `HandSource` | The interface: `frames: StateFlow<HandsFrame>`, `availability: StateFlow<HandAvailability>`, `start(scope)`, `stop()` |
| `ArCoreHandSource(session, hasPermission, tickMs = 16)` | On a device. It enables hand tracking in the session config (keeping your other settings), samples both hands and the head, and logs under `XrToolkitHands` |
| `NoHandSource` | No hand tracking. It reports `UNSUPPORTED` once started |
| `SimulatedHandSource` | In `toolkit-sim`, for the emulator and tests |

Your app requests the hand-tracking permission (`android.permission.HAND_TRACKING`) and passes `hasPermission`.

## Recognizers

Every threshold is in a public config data class, so you can tune it on your device without forking.

| Recognizer | Config (defaults) | Result |
|---|---|---|
| `PalmUpRecognizer` | `PalmUpConfig(facingAngleDeg = 45, hideAngleDeg = 60, openDistanceM = 0.07, dwellMs = 300, graceMs = 500)`; properties `sides` (both hands) and `pinchSuppressM` (0, off), see [system gestures](commands.md#system-gestures) | `PalmUpState(shown, side, palm)` |
| `PinchRecognizer` (one per hand) | `PinchConfig(pinchM = 0.02, releaseM = 0.035)` | `Boolean` |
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

## Maths

`Vec3`, `Quat` (including `lookRotation`, `axisAngle` and `fromAxes`), `Pose3` (`transformPoint`,
`inverseTransformPoint`, `compose`, `inverse`), `Ray3` and `RectDp`. These are small and allocation-light, with no dependency
on the XR libraries.
