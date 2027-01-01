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
| Sources that keep a value and return it (`HeadGazeTargetSource`) | 0 B/frame |
| The game kit's shaping into a caller's array (`StickShaping.shapeInto`, `radialInto`, `axis`) | 0 B/frame |
| Paths that return a new object (`PalmUpState`, `PokeResult`, `PokeOrPinchResult`, `StickState`, `HoldState`, `DwellTimer.State`, `FarPointerResult`, `ManipulationState`, `HandMenuState`, a solver's `Pose3`, a `RenderedPanel`) | The measured value plus 10 % |
| Hand sources (one new `HandFrame` per hand per frame) | None; recorded below |

### Writing a budget test

New per-frame APIs come with a budget test. The helper is test code only (`toolkit-core/src/sharedTest`, compiled into
the unit tests of toolkit-core, toolkit-solvers, toolkit-commands, toolkit-ui, toolkit-render and toolkit-kit-game;
never published):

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
  20,000. It reads `ThreadMXBean.getCurrentThreadAllocatedBytes` for the test thread around each measured pass, so
  the numbers are exact bytes. It reports the median pass, divided by the frames in a pass. Every pass replays the
  same frames with a fresh subject, so the code allocates the same bytes in each. A one-off lands in one pass and is
  left out: on a busy machine, the JIT can have the test thread load classes in the measured window (about 46 KB when
  `HandMenuEngine`'s compiled code loads `Ray3` and `FarHit`). Averaged over all passes of a 20,000-frame window, a
  one-off of that size adds about 2.3 B/frame, enough to fail a budget of 0 or 2.
- Bytes allocated once per subject, such as a cached result, are in every pass. Spread over its frames they stay
  under the 1 B/frame tolerance, so a budget of 0 allows them.
- Keep the result alive by writing it to a field (`sink = r.update(f)`). The step returns nothing, so the harness
  boxes nothing.
- The unit-test JVMs of those modules run with `-XX:-DoEscapeAnalysis`. HotSpot's escape analysis removes short-lived
  objects that ART still allocates; with it on, `PinchRecognizer.update` reads about 4 B/frame instead of 40. The
  helper refuses to measure without the flag (for example in an IDE run that drops it).

## Baseline

Measured on the JVM (JDK 21, escape analysis off) over the recordings named. "Before" is the 0.4.0 code, "now" the
current code. Bytes per frame are exact for that JVM (compressed references: a `Vec3` is 24 B, a boxed `Float` 16 B);
ART object sizes are similar but not the same, so read the bytes as relative. A fraction of a byte comes from a result
cached once per subject. The time columns are an order of magnitude only (single runs; differences of a few tens of
nanoseconds are noise): the JVM runs without escape analysis here, and a headset's CPU is slower.

| Path | Workload | Bytes/frame before | Bytes/frame now | Time/frame before | Time/frame now | Budget |
|---|---|---:|---:|---:|---:|---:|
| `PinchRecognizer.update` | pinch-basic | 40 | 0 | 14 ns | 14 ns | 0 |
| `PinchRecognizer.update`, no hand | no hands | 0 | 0 | 9 ns | 8 ns | 0 |
| `TrackingGrace.update` | stick-lost-500 | 16.6 | 0 | 14 ns | 10 ns | 0 |
| `HoldToConfirm.update` | pinch-hold | 24.5 | 17.7 | 16 ns | 38 ns | 20 |
| `DwellTimer.update` | 2 s on a key, 1 s off | 47.5 | 17.9 | 23 ns | 20 ns | 20 |
| `PalmUpRecognizer.update` | palm-up | 630 | 112 | 305 ns | 92 ns | 123 |
| `PalmUpRecognizer.update`, no hand | no hands | 208 | 0.1 | 86 ns | 57 ns | 0 |
| `PokeStateMachine.update` | poke-button | 177 | 98.2 | 107 ns | 91 ns | 109 |
| `PokeStateMachine.update`, no hand | no hands | 80.4 | 1.2 | 36 ns | 14 ns | 2 |
| `PokeOrPinchButtons.update`, poke | poke-button | 1,011 | 227 | 387 ns | 111 ns | 250 |
| `PokeOrPinchButtons.update`, pinch | near-pinch-button | 1,009 | 226 | 551 ns | 206 ns | 249 |
| `PokeOrPinchButtons.update`, no hand | no hands | 177 | 33.6 | 96 ns | 105 ns | 37 |
| `PinchDragStick.update` | stick-drag-right | 342 | 154 | 150 ns | 120 ns | 170 |
| `PinchDragStick.update`, no hand | no hands | 32 | 0 | 15 ns | 9 ns | 0 |
| `FlightSticks.update` (game kit; two sticks and their shaping: only the result) | flight-two-hands | new | 21.3 | new | 65 ns | 24 |
| `FlightSticks.updateInto` (the same, written into the caller's array; timed after `update` in the same run) | flight-two-hands | new | 0 | new | 41 ns | 0 |
| `FlightSticks.update`, no hand | no hands | new | 0 | new | 29 ns | 0 |
| `HandRay.update` | far-pointer | 1,082 | 378 | 271 ns | 138 ns | 416 |
| `HandRay.update`, no hand | no hands | 0 | 0 | 8 ns | 4 ns | 0 |
| `FarPointer.update` | far-pointer | 2,211 | 907 | 982 ns | 303 ns | 998 |
| `FarPointer.update`, no hand | no hands | 256 | 34.5 | 161 ns | 48 ns | 39 |
| `FarPointer.update`, a press slipping within `pressSlopDeg` (1 degree; the margin test allocates nothing) | far-pointer-slip | new | 900 | new | 239 ns | 998 |
| `HeadGazeDwell.update` | head on a far panel | 1,327 | 595 | 397 ns | 192 ns | 655 |
| `HeadGazeTargetSource.update` (the caller's hits) | head turning across two entities and off them | new | 0 | new | 23 ns | 0 |
| `InteractionRegistry.report`, unchanged contributions, 3 controls | the same map every frame | 1,169 | 37.5 | 328 ns | 68 ns | 42 |
| `FollowSolver.update` | head turning 60 degrees and back | 755 | 561 | 280 ns | 221 ns | 618 |
| `NearMenuPlacement.update` | the same | 755 | 561 | 256 ns | 227 ns | 618 |
| `HandConstraintSolver.solve` | palm-up | 368 | 368 | 108 ns | 107 ns | 405 |
| `SolverChain.update` (follow, fixed distance, face user) | head turning 60 degrees and back | new | 647 | new | 183 ns | 712 |
| `ManipulationMath.applyConstraints` (move axes, rotation axes, fixed distance, face user) | stick-drag-right | new | 720 | new | 197 ns | 792 |
| `RenderedPanel.of` (the probe's read, without SceneCore) | head turning 60 degrees and back | new | 32 | new | 23 ns | 35 |
| `RenderedPanel.toSize` and `toDrawn` | head turning 60 degrees and back | new | 0 | new | 21 ns | 0 |
| `ObjectManipulator.update`, near grab | stick-drag-right | 1,210 | 397 | 480 ns | 229 ns | 437 |
| `ObjectManipulator.update`, far grab | far-pointer | 2,703 | 1,101 | 1,083 ns | 1,207 ns | 1,211 |
| `ObjectManipulator.update`, no hand | no hands | 584 | 152 | 197 ns | 54 ns | 168 |
| `ObjectManipulator.update`, near grab, with `smoothing` | stick-drag-right | new | 465 | new | 208 ns | 511 |
| `ObjectManipulator.update`, far grab, with `smoothing` and `rayPaddingDeg` | far-pointer | new | 1,195 | new | 768 ns | 1,314 |
| `ObjectManipulator.farGrabGrace` (an arbitration recipe's per-frame test) | manip-far-drift | new | 559 | new | 101 ns | 610 |
| `SystemRayInput.onEvent` and `ObjectManipulator.update`, a far grab by the system's pointer, with `smoothing` and `rayPaddingDeg` | one press, then a move per frame | new | 627 | new | 294 ns | 690 |
| `ObjectManipulator.update`, a handle hovered by the system's pointer, `BoundsControl.farRadiusDeg` 2.5 | the ray circling a corner of the vice 1.5 m away | new | 5,816 | new | 1,568 ns | 6,398 |
| `HandMenuEngine.update` | the sample's hand-menu-poke | 2,478 | 1,746 | 740 ns | 496 ns | 1,922 |
| `HandMenuEngine.update`, no hand | no hands | 328 | 1.3 | 169 ns | 73 ns | 2 |
| `XrUiViewTransition.update`, a view waiting for a held hand | a frame every 16 ms | new | 0 | new | 10 ns | 0 |
| `HandRecording.frameAt` (replay) | stick-drag-right | 0 | 0 | 66 ns | 67 ns | none |
| `HandShapeModel.joints` (one simulated hand) | an aiming hand | 22,816 | 14,416 | 4,428 ns | 2,823 ns | none |

`ArCoreHandSource` cannot run on the JVM. It builds a new `HandFrame` with a 26-joint map for each tracked hand on each
frame, like `HandShapeModel.joints` above, which is why hand sources have no budget.

What changed, without any change to the public API or to results (the conformance fixtures and the sample's
screenshots are unchanged, and a unit test checks that the written-out maths gives the same bits):

- `Vec3.distanceTo`, `Quat.rotate`, `Pose3.transformPoint` and `Pose3.inverseTransformPoint` compute with scalars and
  allocate only their result. Most of the drop on every path comes from here.
- No boxed numbers per frame: `PinchRecognizer` passed its distance as a `Float?`, `TrackingGrace`, `DwellTimer`,
  `PinchDragStick` and `FollowSolver` kept their last time as a `Long?`.
- Results that do not change are shared immutable instances: the idle `PokeResult`, `StickState`, `HoldState`,
  `DwellTimer.State` and the hidden `HandMenuState`; `FarPointer` and `HeadGazeDwell` keep their idle results while
  the targets' buttons stay the same.
- Index loops instead of `filter`, `any` and iterators on the per-frame paths (`PalmUpRecognizer`,
  `PokeOrPinchButtons`, `ObjectManipulator`); `ObjectManipulator` returns shared constant sets of hands.
- `InteractionRegistry.report` with the same contributions as last time does nothing (it rebuilt every control's
  merged state, then emitted nothing because the result was equal).

## Pre-display checks

The [pre-display checks](render.md#pre-display-checks) run once per view, on `Dispatchers.Default`, never in the frame
loop: their budget is per view. `ProbeBudgetTest` measures the geometry probe on the JVM (JDK 21, escape analysis off),
on the XREAL Aura profile under `IndustrialGlasses`; the budget is the measured value plus 10 %.

| Path | Workload | Bytes/view | Time/view | Budget |
|---|---|---:|---:|---:|
| `XrUiProbe.probe` | one card of 16 buttons, poked (792 synthetic frames) | 643,842 | 0.25 ms | 708,200 |
| `XrUiProbe.probe` | the same 16 buttons, far pointer | 367,064 | 0.10 ms | 403,800 |
| `XrUiProbe.probe` | `pump-overview`, system input (geometry only, nothing probed) | 37,920 | 0.016 ms | 41,700 |
| `XrUiProbe.probe` | `pump-overview` with a scene of 100 entities (the cover check) | 46,696 | 0.04 ms | 51,400 |

A synthetic poking hand carries only the two joints a poke reads (the index and thumb tips): a whole simulated hand
(`HandShapeModel.joints`, 14 KB) per frame made the 16-button probe allocate 7.4 MB. The target on a headset, 20 ms for
up to 16 probed controls, is a target and not a commitment: it is set when it has been measured on a device.
`XrUiPreDisplayReport.validateNanos` and `probeNanos` report the time on the device for each view. The cover check's
time grows with the number of entities in the scene (8 corners each, against each card in view); there is no limit on
their number. It allocates nothing per corner: the bytes are the notes, the covers and their messages.

## From submit to swap

A generated view goes through the whole pipeline once, off the frame loop: [`XrUiHost.submit`](render.md#showing-a-view)
parses it, runs the renderer's own check and the pre-display check (the validator and the probe) on its worker
(`Dispatchers.Default`), then swaps the checked view in on the host's scope (the main thread for `rememberXrUiHost`).
Until then the current view stays: nothing blank and nothing half-checked is shown. Generating the description is not
part of the toolkit and not counted here.

`SubmitLatencyTest` in toolkit-render measures it on the JVM (JDK 21, escape analysis off; the median of 300 runs after
300 to warm up, over three runs of the test on one machine). "Submit to swap" is wall-clock time with real threads: the
worker on `Dispatchers.Default`, the swap on a single thread standing in for the main thread, with
`XrUiViewTransition.None` (no wait for the hands, no fade). Each workload is on the XREAL Aura's profile under
`IndustrialGlasses` with system input, unless the workload says otherwise:

| Workload | Parse | Checks | Submit to swap |
|---|---:|---:|---:|
| `pump-overview` | 20 to 26 µs | 87 to 125 µs | 0.10 to 0.17 ms |
| `pump-details` | 21 to 24 µs | 67 to 81 µs | 0.11 to 0.15 ms |
| `pump-sensor` | 23 to 24 µs | 78 to 84 µs | 0.14 to 0.19 ms |
| `pump-record` | 18 to 23 µs | 58 to 78 µs | 0.11 to 0.13 ms |
| `pump-note` | 14 to 19 µs | 48 to 59 µs | 0.11 to 0.12 ms |
| 64 nodes, the format's limit (`ImmersiveVR` on the Aura) | 48 to 55 µs | 113 to 146 µs | 0.18 to 0.21 ms |
| 16 poked buttons, the probe's heaviest case (`ImmersiveVR` on the Meta Quest 3) | 20 to 36 µs | 238 to 351 µs | 0.28 to 0.37 ms |

Once the view is shown, `XrUiSpatialPanels` places its cards (`XrUiHost.placement`) on the main thread, once per view
and not on every frame: 9 to 29 µs for these workloads. A submit allocates 832 B on the main thread (the swap and
the coroutine's resumption), against 144 KB for parsing the 64-node view alone; the test fails if parsing or a check
runs on the main thread.

The test fails only when a median goes over 50 ms, about 100 times the figures above. Wall-clock time on a shared
CI runner is noisy (a median there once went over an earlier 5 ms bound with no code change), so this bound catches
a large regression, not a small one. The test that parsing and the checks run off the main thread is the one that
matters.

**No cache, no incremental validation.** We evaluated caching each verdict by the report's `hash` and checking again
only the text and references when a template's text changes. We did not build either. The whole pipeline takes well
under 1 ms on the JVM, less than a tenth of one 90 Hz frame, and it runs off the frame loop. A cache key would have to
cover every input of the verdict: the description, the rule and device profiles, the installed kits and their sizes,
the registry's actions and consequences, the data source's IDs, the default slot and the probe's settings. The
registry and the data source can change at any time. A stale entry would show a view that should be refused, which
costs more than the microseconds saved. Text also changes the layout estimate, and with it the layout rules, the
probe's geometry, `V-VOICE-001` and `V-CLAIM-001`, so an incremental check would rarely skip anything. If a device
measurement shows the checks matter, the cache is the place to start.

**Targets.** On a headset, a 64-node view should take at most 100 ms from submit to swap, generation not counted, and
the probe at most 20 ms for up to 16 probed controls. Both are targets, not commitments. The JVM numbers above are
more than 250 times below 100 ms, but a headset's CPU is slower and ART is not HotSpot. The targets are set or changed
once `validateNanos` and `probeNanos` (and the time to the swap) have been measured on a device.

## Godot plugin (C#)

The plugin's core library has the same guard: `AllocationTest` in `godot/dotnet/DataMesh.Xr.Core.Tests` replays the
conformance recordings and counts the bytes the test thread allocates per frame with
`GC.GetAllocatedBytesForCurrentThread()`. Like `perFrame`, it counts each pass of the recording on its own and
reports the median pass, divided by the frames in a pass, so a one-off in one pass does not move the figure. The maths
types there are structs, so more paths reach 0.

| Path | Bytes/frame | Ceiling |
|---|---:|---:|
| `PinchRecognizer`, `TrackingGrace`, `HoldToConfirm`, `PalmUpRecognizer`, `HandRay`, `PinchDragStick`, `FollowSolver`, `SolverChain`, `HandConstraintSolver` | 0 | 0 |
| `PokeStateMachine` | 96 | 106 |
| `PokeOrPinchButtons` | 352 | 388 |
| `FarPointer` (also with a press slipping within `PressSlopDeg`) | 216 | 238 |
| `HandMenuEngine` | 296 | 326 |
| `ObjectManipulator` (two hands with two constraints; with `Smoothing` and `RayPaddingDeg`, the same) | 566 | 623 |
| `ObjectManipulator.FarGrabGrace` | 0 | 0 |
| `DwellTimer<int>.Update`, `HeadGazeTargetSource.Update` (the head turning across two entities, the target changing) | 0 | 0 |
| `StickShaping.Shape`, `StickShaping.Radial`, `FlightSticks.Update` (per axis and radial) | 0 | 0 |
| `HeadGazeDwell.Update` (the head on a far panel's buttons) | 232 | 255 |

The `HandMenuEngine` figure is an average over the sample's hand-menu recording: frames with the menu hidden allocate
nothing, because the hidden state is cached.

## Recompositions

`RecompositionTest` in toolkit-ui counts recompositions with Compose's experimental `CompositionObserver` (opted in
in the test only). A host recomposes on every frame, as an app driven by a hand source does, and passes the component
its inputs.

| Component and input | Frames | Recomposed on |
|---|---:|---:|
| `HandMenu(commands, visuals)`, the same list instances | 120 | 0 |
| `HandMenu(commands, visuals)`, a new but equal `visuals` list each frame | 120 | 0 |
| `HandMenu(commands, visuals)`, a new but equal `commands` list (the same command instances) each frame | 120 | 0 |
| `HandMenu(commands, visuals)`, commands rebuilt with new `onClick` lambdas each frame | 120 | 120 |
| `HandMenu(commands, visuals)`, 12 changes of one button's visual | 120 | 12 |
| `HandMenu(commands, visuals: State<List<PressVisual>>)`, the state set to a new but equal list each frame | 120 | 0 |
| `HandMenu(commands, visuals: State<List<PressVisual>>)`, 12 changes of one button's visual | 120 | 12 |
| `CommandDock(commands, cardWidth, state)`, the same inputs | 120 | 0 |
| `CommandDock(commands, cardWidth, state)`, 12 changes of the hovered button | 120 | 12 |

`HandMenuEngine` returns a new `HandMenuState`, with a new but equal `visuals` list, on every frame. toolkit-ui's
Compose compiler [stability configuration](../toolkit-ui/compose-stability.conf) declares `kotlin.collections.List`,
`PressVisual` and `XrCommand` stable, so its components compare such parameters with `equals` and skip on an equal new
list; apps need no configuration of their own. A list counts as stable when its element type does, so this holds for
every `List` parameter of toolkit-ui with stable elements. Two things still recompose:

- `XrCommand` compares `onClick` by reference, so commands rebuilt with new lambdas are not equal. Build the commands
  once (`remember`) or from lambdas that do not change; the Compose compiler already remembers a lambda written in a
  composable while what it captures stays equal.
- A list changed in place is equal to itself, so changing it does not recompose (as before): pass a new list.

The `State` overload still helps when only the visuals change: reading the state inside the menu means its caller does
not recompose at all.

```kotlin
val visuals = remember { mutableStateOf(emptyList<PressVisual>()) }
// In the frame loop: visuals.value = engine.update(frame, commands.size, enabled, metresPerDp).visuals
HandMenu(commands, visuals)
```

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

Microbenchmark on the Android XR emulator (API 34, debuggable build; one iteration is one frame of the recording),
the 0.4.0 code and now:

| Benchmark | Time/frame before | Time/frame now | Allocations/frame before | Allocations/frame now |
|---|---:|---:|---:|---:|
| `PinchRecognizer.update` | 95 ns | 55 ns | 2 | 0 |
| `PokeStateMachine.update` | 244 ns | 156 ns | 6 | 3 |
| `PalmUpRecognizer.update` | 656 ns | 307 ns | 23 | 4 |
| `FarPointer.update` | 2,748 ns | 1,034 ns | 90 | 36 |
| `HandMenuEngine.update` | 3,816 ns | 3,220 ns | 101 | 75 |

The allocation counts on ART follow the JVM bytes: before, `PinchRecognizer` made the same two objects (a `Vec3` and
a boxed `Float`).

Frame timing needs a device. On the Android XR emulator, Jetpack Macrobenchmark's `FrameTimingMetric` finds no frame
timeline slices for the sample in Full Space ("Observed no expect/actual slices in trace"), and `dumpsys gfxinfo`
counts only a few frames in five seconds, so neither gives usable numbers there.
