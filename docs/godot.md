# Godot plugin

The toolkit's hand interactions for Godot 4.8 .NET apps on OpenXR headsets: Android XR, Meta Quest and Pico. The
add-on lives in [`godot/addons/datamesh_xr_toolkit/`](../godot/addons/datamesh_xr_toolkit/); its
[README](../godot/addons/datamesh_xr_toolkit/README.md) covers installation and every node.

## What it is

Two layers, both C#:

- **Core** (`Core/`, pure C# without Godot references): the same interaction logic as the Kotlin libraries, with the same type
  names and thresholds: pinch with optional adaptive release, poke, pinch-drag stick, tracking-loss grace,
  poke-or-pinch buttons with aim memory, hold to confirm, interaction state, commands, theme presets, the recording
  format; since 0.2 also palm up (`PalmUpRecognizer`), the hand menu's logic (`HandMenuEngine`, `HandMenuLayout`), the
  hand ray and far pointer (`HandRay`, `FarPointer`), the solvers a hand menu and a near menu need
  (`HandConstraintSolver`, `FollowSolver`, `NearMenuPlacement`), solver chaining (`SolverChain`, `PoseSteps`) and voice
  command matching (`CommandMatcher`). Time is always the caller's millisecond timestamp.
  `dotnet test godot/dotnet/DataMesh.Xr.Core.Tests` runs its unit tests and every case in
  [conformance/](../conformance/README.md) against the Kotlin results (all subjects; none skipped).
- **Nodes** (`Nodes/`): `XrHandSource` (OpenXR hand trackers to `HandsFrame`), `XrButton3D` / `XrButtonGroup`,
  `XrPinchStick`, `XrStyle` (theme by blend mode), `XrPanel`, `XrLabel` / `XrText`, `XrMessageBar`, `XrSynth`,
  `XrHandSim`.

It builds on Godot's own OpenXR support (`XRHandTracker`, 26 joints in the same order as the toolkit's `HandJoint`).
General pointers, pickup and locomotion are left to [Godot XR Tools](https://github.com/GodotVR/godot-xr-tools);
the nodes work alongside its `XROrigin3D` / `XRController3D` setup.

Voice: Godot has no speech recognizer of its own. The core matches transcripts your app gets from an engine of its
choice (`CommandMatcher`, the same rules as the Kotlin toolkit); it does not record audio. The core's solver chain has
no surface step (the Kotlin one hit-tests world anchors; in Godot use a physics ray cast in your own `PoseStep`).

Allocation: the core's per-frame paths that return a value (pinch, tracking grace, hold, palm up, hand ray, stick,
follow, hand constraint, solver chain) allocate nothing per frame; paths that return a result object (poke,
poke-or-pinch, far pointer, hand menu) stay within the ceilings checked by `AllocationTest`.

Tutorials: [G1, a row of buttons](tutorials/g1-button-row.md) and
[G2, simulated hands and replay](tutorials/g2-simulated-hands-and-replay.md).

## Simulated hands and replay

`XrHandSim` registers fake `XRHandTracker`s with `XRServer.AddTracker`, so the read path is exactly the one a headset
uses: code written against real hands runs unchanged in the editor, on the desktop and headless. It takes poses from
code or the keyboard and replays recordings in the toolkit's [recording format](recording.md), either on the clock
or frame by frame with the recorded times (the conformance rule). `FixedStepMs` gives a virtual clock for repeatable
runs.

## Tests

`godot/tests/run.sh <godot binary>` builds the project, imports it and runs every `godot/tests/test_*.tscn` headless.
Each test prints one `XRTEST <name> PASS|FAIL` line and exits non-zero on failure; an exception or a hang (frame
watchdog) also fails. They run on the simulated hands with a 16 ms virtual clock:

| Test | Checks |
|---|---|
| `test_button` | Poke click on release; pinch click; a pinch between neighbours presses one; aim grace and its expiry; disabled buttons; a short hold does nothing, a long one fires once while held and the release adds nothing; a button pinch never starts a stick |
| `test_stick` | Axes while dragging; short loss keeps the stick, long loss releases it; a new stick needs the fingers to open; `Release()`; axes follow the stick's frame |
| `test_replay` | A scripted click recorded, written as text, read back and replayed (frame by frame and timed) clicks on the same frame; the `poke-or-pinch` and `pinch-drag-stick` conformance cases replayed through the nodes give the Kotlin clicks, stick activity and axes |
| `test_theme` | Additive for an additive display, Passthrough for alpha blend and opaque, Additive without XR; override; buttons paint with the theme in effect |
| `test_text` | Labels shrink to their width, right to left for Arabic and Hebrew, CJK variants, the CJK fallback hook (set when the system has a CJK font, cleared otherwise); the message bar's priorities and two-line limit; panel progress |
| `test_synth` | Looping streams carry the 8-sample pad repeating the loop's start; loop noise is seamless with an RMS of 1; cue lengths and silent ends |
| `test_sim` | The simulator registers and removes the trackers, poses them from code and the keyboard |
| `test_demo` | The demo scene loads and its scripted hands press a button, use the stick and complete the hold |

CI (`.github/workflows/godot.yml`): `godot-core` runs the core tests and conformance cases; `godot-headless` downloads
the official Godot 4.8-stable .NET Linux build, checks it against the release's `SHA512-SUMS.txt`, caches it and runs
`run.sh`.

## Verified and pending

| What | Status |
|---|---|
| Core logic and conformance cases (Kotlin results) | Verified: `dotnet test`, CI |
| Nodes on simulated hands, headless (Linux CI, macOS) | Verified: `run.sh`, CI |
| Desktop rendering of the demo (buttons, hold fill, stick, RTL and CJK labels) | Checked by eye on macOS (Movie Maker frames) |
| Android XR export and hands on a device | Pending: no device run yet |
| Meta Quest export and hands on a device | Pending |
| Pico export and hands on a device | Pending |
| Thresholds per device (pinch, poke depth, aim margin, stick travel) | Pending: defaults are the shared starting points |

## Devices

All three device families use Godot's core OpenXR interface and `XR_EXT_hand_tracking`; the add-on has no
vendor-specific code. Export each with the official [Godot OpenXR Vendors plugin](https://github.com/GodotVR/godot_openxr_vendors)
(its Android XR, Meta and Pico export presets and manifests). Godot 4.6 and later ship the Khronos OpenXR loader, so
no vendor loader is needed. The add-on does not bundle the vendors plugin.

| | Android XR | Meta Quest | Pico |
|---|---|---|---|
| Display | Optical see-through (additive) on some devices, video see-through on others | Video see-through (alpha blend) | Video see-through (alpha blend) |
| Theme picked | Additive or Passthrough, from the blend mode | Passthrough | Passthrough |
| Hand tracking | `XR_EXT_hand_tracking`, plus `XR_EXT_hand_interaction` | `XR_EXT_hand_tracking`; the vendors plugin adds Meta's aim and mesh extensions | `XR_EXT_hand_tracking` (extension coverage not checked yet) |
| System gesture | Palm toward the face, then pinch: opens the launcher | Look at the palm, then pinch: opens the system menu | Similar gesture (not checked yet) |

Notes:

- **System gestures.** A pinch with the palm facing the user can open the system UI on all three. Place buttons and
  sticks where the hand is palm down or sideways, and keep this in mind when tuning.
- **Controllers.** Some headsets register themselves as a gamepad (XREAL devices show up in
  `Input.GetConnectedJoypads()` with "XREAL" in the name). When deciding whether a real controller is connected,
  skip such devices instead of counting joypads.
- **Foveated rendering.** On an optical see-through device the engine reported foveation as unsupported, and turning
  it on anyway lowered the frame rate (about 63 instead of 72 fps). Leave it off there; measure before enabling it
  elsewhere.
- **Render size.** Raising `RenderTargetSizeMultiplier` sharpens text but costs GPU time quickly; compare the same
  view back and forth and keep a margin under the frame budget.
- **CJK text.** Call `XrText.UseCjkFallback()` at start-up and after a locale change, so Chinese, Japanese and Korean
  text next to Latin punctuation does not render as boxes. On Android the system's Noto CJK collection is used. When
  the engine cannot read the system's pick (some recent macOS versions ship their CJK UI font in a newer format), it
  tries common CJK families by name. Whether a device needs the fallback is still to be checked on each device.
- **Thresholds.** The defaults (pinch 20 mm on and 35 mm off, poke travel 12 mm, aim margin 20 mm, stick travel
  60 mm) are shared starting points. Recordings from each device kept apart will be used to tune per-device values.
