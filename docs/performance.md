# Performance

Per-frame code runs at the display rate (often 72 to 90 Hz) for as long as the app is open. Each object it allocates
adds work for the garbage collector, and on head-worn devices CPU time turns into heat and thermal throttling. The
toolkit measures what its per-frame paths allocate, holds them to budgets in unit tests, and counts recompositions of
the components that are redrawn every frame.

The numbers here guard against regressions; they are not a frame-rate promise. A frame rate depends on the device and
on the app.

## Allocation budgets

Budgets are tiered, because some APIs allocate by design: `Vec3`, `Quat` and `Pose3` are immutable data classes, a
`HandFrame` holds a `Map` of joints, and many updates return a new result object. Changing that would break the public
API, so the tiers follow it:

| Path | Budget |
|---|---|
| Recognizers that return a `Boolean` (`PinchRecognizer`, `TrackingGrace`) | 0 B/frame in steady state |
| No hand (tracking lost, idle) on paths that return a `Boolean` or null (`PinchRecognizer`, `HandRay`) | 0 B/frame |
| Paths that return a new object (`PalmUpState`, `PokeResult`, `PokeOrPinchResult`, `StickState`, `HoldState`, `DwellTimer.State`, `FarPointerResult`, `ManipulationState`, `HandMenuState`, a solver's `Pose3`) | The measured value plus 10 % |
| Hand sources (one new `HandFrame` per hand per frame) | None; recorded below |

### Writing a budget test

New per-frame APIs come with a budget test. The helper is test code only (`toolkit-core/src/sharedTest`, compiled into
the unit tests of toolkit-core, toolkit-solvers, toolkit-commands and toolkit-ui; never published):

```kotlin
private var pinching = false

@Test fun pinchRecognizer() {
    val frames = Recordings.frames("pinch-basic")   // a recording from conformance/
    val m = Allocations.perFrame(frames, { PinchRecognizer() }) { r, f -> pinching = r.update(f.right) }
    Allocations.assertAtMost("PinchRecognizer.update", m, 0.0)
}
```

- The workload replays the [conformance](../conformance/README.md) recordings (or the sample's, with
  `Recordings.sample`). Prepare inputs that the caller would compute (a panel-local fingertip, a list of targets)
  before measuring, so their cost is not counted. Pass frames of your own type when the step needs more than a
  `HandsFrame`.
- `perFrame` makes one subject per pass outside the measured window, runs 20,000 frames to warm up and then measures
  20,000. It reads `ThreadMXBean.getCurrentThreadAllocatedBytes` for the test thread, so the number is exact bytes,
  averaged per frame.
- Keep the result alive by writing it to a field (`sink = r.update(f)`). The step returns nothing, so the harness
  boxes nothing.
- The unit-test JVMs of those modules run with `-XX:-DoEscapeAnalysis`. HotSpot's escape analysis removes short-lived
  objects that ART still allocates; with it on, `PinchRecognizer.update` reads about 4 B/frame instead of 40. The
  helper refuses to measure without the flag (for example in an IDE run that drops it).

## Baseline

Measured on the JVM (JDK 21, escape analysis off) over the recordings named; bytes per frame are exact for that JVM
(compressed references: a `Vec3` is 24 B, a boxed `Float` 16 B). ART object sizes are similar but not the same, so
read the bytes as relative. The time column is only an order of magnitude: the JVM runs without escape analysis here,
and a headset's CPU is slower.

| Path | Workload | Bytes/frame | Time/frame | Budget |
|---|---|---:|---:|---:|
| `PinchRecognizer.update` | pinch-basic | 40 | 16 ns | 44 |
| `PinchRecognizer.update`, no hand | no hands | 0 | 11 ns | 0 |
| `TrackingGrace.update` | stick-lost-500 | 16.6 | 14 ns | 19 |
| `HoldToConfirm.update` | pinch-hold | 24.5 | 34 ns | 27 |
| `DwellTimer.update` | 2 s on a key, 1 s off | 47.5 | 29 ns | 53 |
| `PalmUpRecognizer.update` | palm-up | 630 | 303 ns | 693 |
| `PalmUpRecognizer.update`, no hand | no hands | 208 | 86 ns | 229 |
| `PokeStateMachine.update` | poke-button | 177 | 142 ns | 195 |
| `PokeStateMachine.update`, no hand | no hands | 80 | 71 ns | 89 |
| `PokeOrPinchButtons.update`, poke | poke-button | 1,011 | 398 ns | 1,112 |
| `PokeOrPinchButtons.update`, pinch | near-pinch-button | 1,009 | 465 ns | 1,110 |
| `PokeOrPinchButtons.update`, no hand | no hands | 177 | 506 ns | 195 |
| `PinchDragStick.update` | stick-drag-right | 342 | 130 ns | 377 |
| `PinchDragStick.update`, no hand | no hands | 32 | 13 ns | 36 |
| `HandRay.update` | far-pointer | 1,082 | 344 ns | 1,191 |
| `HandRay.update`, no hand | no hands | 0 | 6 ns | 0 |
| `FarPointer.update` | far-pointer | 2,211 | 891 ns | 2,432 |
| `FarPointer.update`, no hand | no hands | 256 | 148 ns | 282 |
| `HeadGazeDwell.update` | head on a far panel | 1,327 | 423 ns | 1,460 |
| `InteractionRegistry.report`, unchanged contributions, 3 controls | the same map every frame | 1,169 | 337 ns | 1,286 |
| `FollowSolver.update` | head turning 60 degrees and back | 755 | 247 ns | 831 |
| `NearMenuPlacement.update` | the same | 755 | 250 ns | 831 |
| `HandConstraintSolver.solve` | palm-up | 368 | 101 ns | 405 |
| `ObjectManipulator.update`, near grab | stick-drag-right | 1,210 | 416 ns | 1,332 |
| `ObjectManipulator.update`, far grab | far-pointer | 2,703 | 1,099 ns | 2,974 |
| `ObjectManipulator.update`, no hand | no hands | 585 | 184 ns | 643 |
| `HandMenuEngine.update` | the sample's hand-menu-poke | 2,478 | 688 ns | 2,727 |
| `HandMenuEngine.update`, no hand | no hands | 328 | 460 ns | 361 |
| `HandRecording.frameAt` (replay) | stick-drag-right | 0 | 76 ns | none |
| `HandShapeModel.joints` (one simulated hand) | an aiming hand | 22,816 | 4,428 ns | none |

`ArCoreHandSource` cannot run on the JVM. It builds a new `HandFrame` with a 26-joint map for each tracked hand on each
frame, like `HandShapeModel.joints` above, which is why hand sources have no budget.

Where the bytes go, for the two `Boolean` recognizers: `PinchRecognizer` makes one temporary `Vec3` in `distanceTo`
and boxes the distance as a `Float?` (24 + 16 B). `TrackingGrace` boxes its last tracked time as a `Long?` (16 B on
most frames; small values are cached).

## Recompositions

`RecompositionTest` in toolkit-ui counts recompositions with Compose's experimental `CompositionObserver` (opted in
in the test only). A host recomposes on every frame, as an app driven by a hand source does, and passes the component
its inputs.

| Component and input | Frames | Recomposed on |
|---|---:|---:|
| `HandMenu(commands, visuals)`, the same list instances | 120 | 0 |
| `HandMenu(commands, visuals)`, a new but equal `visuals` list each frame | 120 | 120 |
| `HandMenu(commands, visuals)`, 12 changes of one button's visual | 120 | 12 |
| `CommandDock(commands, cardWidth, state)`, the same inputs | 120 | 0 |
| `CommandDock(commands, cardWidth, state)`, 12 changes of the hovered button | 120 | 12 |

A `List` parameter is not a stable type, so Compose compares it by identity: `HandMenu` recomposes whenever it gets a
new list, even an equal one, and `HandMenuEngine` returns a new `HandMenuState` (with a new `visuals` list) on every
frame.

## On a device

The JVM numbers guard against regressions. For absolute numbers on ART:

- Frame times: the sample's diagnostics overlay ([diagnostics](diagnostics.md)) and
  `adb shell dumpsys gfxinfo <package> framestats`.
- Allocation counts and times of the pure hot paths: the Jetpack Microbenchmark module `benchmark/`. It is not
  published and the normal build does not include it (CI never builds it); run it by hand before a release:

  ```bash
  ./gradlew -Pbenchmark=true :benchmark:assembleDebugAndroidTest
  adb install -r -t benchmark/build/outputs/apk/androidTest/debug/benchmark-debug-androidTest.apk
  adb shell am instrument -w com.datamesh.xr.toolkit.benchmark.test/androidx.benchmark.junit4.AndroidBenchmarkRunner
  ```

  The module passes `androidx.benchmark.suppressErrors=EMULATOR,DEBUGGABLE`, so it also runs on an emulator and as a
  debuggable build; numbers from either are only good for comparing two runs on the same machine.

Microbenchmark on the Android XR emulator (API 34, debuggable build; one iteration is one frame of the recording):

| Benchmark | Time/frame | Allocations/frame |
|---|---:|---:|
| `PinchRecognizer.update` | 95 ns | 2 |
| `PokeStateMachine.update` | 244 ns | 6 |
| `PalmUpRecognizer.update` | 656 ns | 23 |
| `FarPointer.update` | 2,748 ns | 90 |
| `HandMenuEngine.update` | 3,816 ns | 101 |

The allocation counts on ART match the JVM bytes: `PinchRecognizer` makes the same two objects (a `Vec3` and a boxed
`Float`).

Frame timing needs a device. On the Android XR emulator, Jetpack Macrobenchmark's `FrameTimingMetric` finds no frame
timeline slices for the sample in Full Space ("Observed no expect/actual slices in trace"), and `dumpsys gfxinfo`
counts only a few frames in five seconds, so neither gives usable numbers there.
