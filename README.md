# DataMesh XR Toolkit

[![Maven Central](https://img.shields.io/maven-central/v/com.datamesh.xr/toolkit-core)](https://central.sonatype.com/artifact/com.datamesh.xr/toolkit-core)
[![CI](https://github.com/DataMeshAI/datamesh-xr-toolkit/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/DataMeshAI/datamesh-xr-toolkit/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![JitPack](https://jitpack.io/v/DataMeshAI/datamesh-xr-toolkit.svg)](https://jitpack.io/#DataMeshAI/datamesh-xr-toolkit)
[![Docs](https://img.shields.io/badge/docs-datameshai.github.io-blue)](https://datameshai.github.io/datamesh-xr-toolkit/)

Interaction and UI building blocks for **native Android XR apps** (Kotlin, Jetpack Compose, Jetpack XR): hand input
and gesture recognizers (palm up, poke, far pinch, head-gaze dwell), one shared interaction state for every input,
placement (follow, pin, tap to place on Jetpack XR anchors), object manipulation with bounds and an app bar, a hand
menu, controls, near menus and dialogs, a pluggable voice layer with "Say it" hints and heard feedback, synthesised
audio cues and themes, plus a hand simulator and hand recording/replay so all of it can be developed and tested
without a headset. The design is inspired by
[MRTK3](https://github.com/MixedRealityToolkit/MixedRealityToolkit-Unity) and built for AI-assisted development: no game
engine, all plain Kotlin, testable from the command line.

> **Status: 0.14 (pre-release, 0.14.0); Godot plugin 0.9.** The API may change between 0.x versions (0.14.0 only adds API; see the [changelog](CHANGELOG.md)).
> Default thresholds are starting points: tune them on your device.

Documentation, tutorials and a gallery of every component: **<https://datameshai.github.io/datamesh-xr-toolkit/>**

## UX building blocks

Recorded from the [sample app](#sample-app) on simulated hands (no headset, no emulator); each name links to its docs.

| Preview | Component | What it does |
|---|---|---|
| <img src="docs/images/blocks/hand-menu.webp" width="280" alt="A left palm turns up, the hand menu appears beside it, the right index finger pokes a button, the palm turns away and the menu hides"> | [`HandMenu`](docs/commands.md) | Up to 8 buttons beside the raised palm; poke one with the other hand. Turning the palm away hides it. |
| <img src="docs/images/blocks/pressable-button.webp" width="280" alt="Three buttons; a fingertip pokes the first and then the second: glow, press depth, release"> | [`PressableButton`](docs/ui.md) | Proximity glow as the fingertip nears, press depth as it pushes in, a click on release. |
| <img src="docs/images/blocks/far-pinch.webp" width="280" alt="A hand ray aims at a far panel and pinches a button, then selects a hand-menu button from afar"> | [`HandRay`, `FarPointer`](docs/far-interaction.md) | Far pinch: aim the hand ray at a target out of reach, pinch to press, release to select. |
| <img src="docs/images/blocks/object-manipulation.webp" width="280" alt="A cube is grabbed and turned, its bounds handles scale and rotate it, then two hands scale it up"> | [`ObjectManipulator`, `BoundsControl`, `XrAppBar`](docs/manipulation.md) | Grab, move and turn with one hand; Adjust shows bounds handles (corners scale, edges turn); two hands scale. |
| <img src="docs/images/blocks/near-menu.webp" width="280" alt="Top-down view: a near menu follows the turning head, is pinned, and stays as the head walks away"> | [`NearMenu`](docs/placement.md) | A floating menu that follows the wearer lazily, or stays where it is pinned. |
| <img src="docs/images/blocks/focus-list.webp" width="280" alt="An accent outline moves down a command list and along a row as D-pad keys are pressed"> | [`XrFocusList`, `XrFocusRow`](docs/commands.md#focus-list) | Commands for a touchpad or D-pad on screens with no hands: focus outline, confirm, move between list and row. |

**[See all components on the docs site →](https://datameshai.github.io/datamesh-xr-toolkit/gallery.html)** (tap to
place, controls, lists with flick scrolling, dialogs, the hand coach, Say-it hints, dwell, the directional arrow, the
pinch-drag stick, hold to confirm, diagnostics, themes, replay, and the Godot plugin).

![Component gallery: the Additive and MRTK3-style presets side by side](docs/images/gallery.png)

## Why this exists

**Inspired by MRTK3, rebuilt for the AI-assisted development era.**

MRTK gave mixed-reality developers a shared vocabulary for interaction: hand menus, near menus, pressable buttons and
solvers. More and more XR code is now written together with AI coding assistants. They work best on top of a
**stable, well-specified interaction layer**, not when every app reinvents hand menus and button feedback from
scratch. DataMesh XR Toolkit brings MRTK3's proven interaction patterns to native Android XR as a small, plain Kotlin
library that both people and AI assistants can understand, extend and verify.

### Lightweight because there is no engine

The toolkit doesn't depend on Unity, Godot or any other game engine. It's Kotlin, Jetpack Compose and Jetpack XR, so
an app built with it is an ordinary Android app. (For apps that are built in Godot, a separate
[Godot plugin](#godot-plugin) re-implements the same interactions in C#.)

- **Everything is text.** There are no editor-only scenes, prefabs, `.meta` files or binary assets. Every change is a
  readable diff that can be reviewed, merged and generated like any other code.
- **The whole library fits in context.** The libraries are a few thousand lines of Kotlin, with KDoc on every public
  symbol and one docs page per module. An assistant can read the relevant source instead of guessing at a large
  engine's behaviour.
- **A command-line loop.** Building, testing and running all go through Gradle and adb. No editor or GUI session is
  needed, so the same loop works on a laptop, in CI and in an automated agent.
- **A small app on the device.** There is no engine runtime to ship, which helps APK size, startup time, battery and
  heat on glasses-class hardware.
- **Native Android, directly.** Camera, ML Kit, speech recognition, WebRTC/video calls, notifications and the rest of
  the Android SDK are called directly, with no bridge between an engine and the platform.

### Verifiable without a headset

- **Pure logic with unit tests.** Gesture recognizers (palm up, poke, pinch) and solvers (follow, hand constraint,
  tap to place, world lock) are pure functions covered by unit tests, and the thresholds live in public config
  objects.
- **A hand simulator.** `SimulatedHandSource` produces palm-up, poke, aim and pinch gestures that the Android XR
  emulator cannot. You drive it from code, the keyboard or adb text commands, so a change can be checked
  end-to-end, including by an automated agent, before anyone puts on a headset.
- **Headless screenshots.** Robolectric screenshot tests render the components on CI, so a visual regression shows
  up in review.
- **A live readout on a device.** The sample's Device mode shows the tuning values (palm angle, poke depth, pinch
  distance, ray, anchor state), so tuning on real hardware is quick.

### A stable surface to build on

- **Explicit API mode and binary-compatibility checks.** The public API is declared on purpose and checked in CI, so
  a breaking change can't slip in unnoticed.
- **One way to do each thing.** A command is defined once (`XrCommand`) and appears as a dock button, a hand-menu
  button and a voice phrase. There is less code to write or generate, and fewer ways for the buttons and the voice
  commands to drift apart.
- **Built on the platform.** It sits on Google's Jetpack XR (Compose for XR, SceneCore, ARCore for Jetpack XR) and
  adds only what the platform lacks.

### For the field: voice first, made for see-through displays

- **Voice first.** Every command can be spoken, so the toolkit works when your hands hold tools or wear gloves.
  Hiding a presenter never silences a command.
- **Presets for optical see-through displays.** On additive displays black is transparent and light is the ink. The
  **Additive** preset (near-black fills, luminous edges, bright text, one pale accent) works there out of the box;
  **MRTK3-style** (retuned so it does not fog), **High contrast** and **Passthrough** presets are included.
- **Accessible by default.** TalkBack semantics and a 48 dp minimum target size are built into every component.

### Open and easy to adopt

- Apache-2.0, with no engine licence or seat fees.
- Published on Maven Central (`com.datamesh.xr`), so one line in Gradle adds it.

### Scope

- Android XR native: Kotlin, Jetpack Compose and Jetpack XR 1.0, `minSdk` 30. Plus a [Godot plugin](#godot-plugin)
  (C#, Godot 4.8 .NET, OpenXR hand tracking) with the same interaction semantics, kept in step by shared
  [conformance fixtures](conformance/). No Unity.
- Apps need `compileSdk` 37.1 (Compose 1.12 and later require it), the Android Gradle Plugin 9.1 or later, and Kotlin
  2.2 or later.
- Input and placement the system already provides, such as ray and pinch on 2D panels, or dragging a panel onto a
  wall or table, is not re-implemented. Tap to place decides *where*; Jetpack XR's anchors hold and render the content
  (see [placement](docs/placement.md#jetpack-xr-or-the-toolkit)). The toolkit adds what
  the system lacks: palm-up hand menus, fingertip poke, far pinch on targets the toolkit hit-tests itself (see
  [far interaction](docs/far-interaction.md) for the boundary), solvers and voice-first commands.
- Not a port of MRTK3. There is no keyboard or editor tooling, and the diagnostics overlay is a readout, not a
  profiler.

## Install

The toolkit is published to [Maven Central](https://central.sonatype.com/artifact/com.datamesh.xr/toolkit-core) as
`com.datamesh.xr:<module>:<version>`. Make sure `mavenCentral()` is in your repositories (it is by default in new
Android projects), then add the modules you need:

```kotlin
// app/build.gradle.kts
dependencies {
    val xrToolkit = "0.14.0"
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // brings commands, solvers, core
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands, debug only
}
```

To start a new app with a theme, commands, a dock, a hand menu, voice and simulated hands already wired, copy the
[starter template](templates/starter/). The [maintenance example](examples/maintenance-app/README.md) is an app an AI
coding agent built from the starter with the toolkit's [skill](skills/datamesh-xr-toolkit/SKILL.md), with the prompt,
the follow-up prompts and the result; [run 2](examples/maintenance-app-run2/README.md) is the same prompt at 0.10.1
with the current skill. The [pump-alarm example](examples/pump-alarm/README.md) shows generated views: UI descriptions,
checked for the device and drawn by `toolkit-render`, on synthetic data.

| Example | What it shows | Kind |
|---|---|---|
| [maintenance-app](examples/maintenance-app/README.md) | An app an AI coding agent built from the starter: procedure card, hand menu, voice, a model to grab | Android XR app |
| [maintenance-app-run2](examples/maintenance-app-run2/README.md) | The same prompt at 0.10.1 with the current skill | Android XR app |
| [pump-alarm](examples/pump-alarm/README.md) | Generated views on synthetic data, the industrial kit, `IndustrialGlasses@1` | Android XR app |
| [godot-arcade](examples/godot-arcade/README.md) | A target-toss game: radial menu, inventory, throwing with Godot XR Tools, a HUD under `MixedRealityGame@1`. Runs in the editor with simulated hands; on Meta Quest 3 and Galaxy XR expected to work, not yet tested | Godot 4.8 .NET game |

Every release is also available from [JitPack](https://jitpack.io) as
`com.github.DataMeshAI.datamesh-xr-toolkit:<module>:<tag>` (add `maven("https://jitpack.io")` to your repositories).

| Module | What it contains | Depends on |
|---|---|---|
| [`toolkit-spec`](docs/spec/ui.md) | The [UI description format](docs/spec/ui.md) for generated views (`datamesh-xr-ui/1.0`): its model, a strict JSON parser with issue codes and paths, a canonical writer and a builder (`XrUiDoc`, `XrUi`); [rule and device profiles](docs/spec/validation.md) and their intersection (`RuleProfile`, `DeviceProfile`, `LayoutLimits`); a [validator](docs/spec/validation.md#the-validator) with a layout estimate (`XrUiValidator`, `XrUiLayout`); plain Kotlin/JVM with no other dependency. New in 0.12 | none |
| [`toolkit-core`](docs/core.md) | Hand input (`HandSource`, `ArCoreHandSource`), recognizers (palm up, pinch, poke), [far pointing](docs/far-interaction.md) (`HandRay`, `FarPointer`), head-gaze [dwell](docs/dwell.md) with an optional eye-gaze source (`EyeGazeSource`), a [pinch-drag stick, tracking grace and poke-or-pinch buttons](docs/core.md#pinch-drag-stick-tracking-grace-and-poke-or-pinch), [interaction state](docs/interaction-state.md) (`InteractionState`, `InteractionRegistry`, `HoldToConfirm`), [input modality](docs/input-modality.md) (`InputModalityTracker`), [arbitration between engines](docs/far-interaction.md#several-engines-on-one-hand-inputarbiter) (`InputArbiter`), [hand recording and replay](docs/recording.md), a hand shape model (`HandShapeModel`), vector maths | spec, Jetpack XR ARCore |
| [`toolkit-solvers`](docs/solvers.md) | Hand constraint, head follow, near-menu follow and pin, tap to place, world anchors rendered on Jetpack XR's `AnchorSpace` ([placement](docs/placement.md)), panel-attached placement, panel frames, constant view size, directional indicator, surface magnetism, solver chain, [object manipulation](docs/manipulation.md) (grab, move, turn, scale, bounds handles, constraints) | core |
| [`toolkit-commands`](docs/commands.md) | `XrCommand`, presenter policy, `HandMenuEngine` (poke, optional far select), hand-menu and dock layout | core, solvers |
| [`toolkit-ui`](docs/ui.md) | Compose components and themes, hand coach, voice hints, audio feedback, diagnostics overlay | commands |
| [`toolkit-render`](docs/render.md) | The renderer of UI descriptions: `XrUiHost` shows a parsed view with the toolkit's components, runs only actions registered in `XrActionRegistry` (an action that needs a confirmation only after a hold), reads values from the app's `XrUiData`, refuses a view that fails a check as a whole and keeps the last one. New in 0.12 | spec, ui |
| [`toolkit-kit-industrial`](docs/kit-industrial.md) | Optional industrial kit (`industrial/1.0`) for `toolkit-render`: a trend readable on glasses (at most 2 lines, current value and threshold lines only), a part highlighted, the app's cutaway model, a voice field and a manually read number confirmed digit by digit; no precision claims. New in 0.12; tested on the emulator, not yet on a device | render, solvers, voice |
| [`toolkit-kit-game`](docs/kit-game.md) | Optional game kit, for now the stick logic: `AxisShape` (travel, dead zone, cross cone and expo per axis), `StickShaping` (per axis or radial) and two-hand flight sticks (`FlightSticks`, preset `Mode2Hands`) on `PinchDragStick`. New in 0.14; tested in the JVM tests, not yet on a device | core |
| [`toolkit-voice`](docs/voice.md) | `SpeechEngine` interface, platform recognizer adapter, `CommandMatcher`, `VoiceCommands`, spoken confirmations (`SystemTextToSpeech`), heard commands as `InteractionState` | commands |
| [`toolkit-voice-vosk`](docs/voice.md#vosk-offline) | Optional Vosk offline recognizer (brings Vosk's native libraries) | voice |
| [`toolkit-sim`](docs/sim.md) | Simulated hands (palm up, poke, aim and pinch), keyboard and adb control, adb recording and replay, debug overlay (**debug builds only**) | core |

## Godot plugin

[`godot/addons/datamesh_xr_toolkit/`](godot/addons/datamesh_xr_toolkit/) is a Godot 4.8 .NET add-on for OpenXR
hand tracking, made for Android XR, Meta Quest and Pico, currently **0.9**. It has not been run on a device yet: on each
of them it is expected to work, untested (see [Devices](#devices)). It has the palm-up hand menu, far pointing with ray and
pinch, solvers and solver chaining, object manipulation (near, far, two hands, bounds handles, constraints, an app
bar), input-modality tracking and an input arbiter, pinch, a pinch-drag stick, poke-or-pinch buttons with hold to
confirm, tracking-loss grace, voice commands from the app's own transcripts, Additive and Passthrough themes chosen
from the display's blend mode, panel and text helpers (right-to-left text, a CJK font fallback), a hint bar,
synthesised cues, simulated hands and replay that drive Godot's own `XRHandTracker`, the parser, validator and a
renderer of [UI descriptions](docs/spec/ui.md) with the built-in device profiles and slot poses, anchoring to an entity
and the context inputs. Its pure C# core has the same type names and semantics as the Kotlin libraries, and both replay the same [conformance fixtures](conformance/)
frame by frame. It is released separately (tags `godot-<version>`); see [Godot](docs/godot.md) for what is verified
headless and what still needs a device.

Clips of the Godot hand menu, far ray, object manipulation, buttons and pinch-drag stick are in the
[gallery](https://datameshai.github.io/datamesh-xr-toolkit/gallery.html#godot-plugin).

## Devices

A device is listed as **Tested** only once the toolkit has run on it. **Expected to work (untested)** means the
platform's documentation says it should run, but we have not run it on that device.

| Device | Kotlin libraries (Jetpack XR) | Godot plugin (OpenXR) |
|---|---|---|
| XREAL Aura (Android XR, wired XR glasses) | **Tested** | Expected to work (untested on a device) |
| Samsung Galaxy XR (Android XR headset) | Expected to work (untested) | Expected to work (untested) |
| Other Android XR headsets and wired XR glasses | Expected to work (untested) | Expected to work (untested) |
| Meta Quest 3 / 3S | Not available (see below) | Expected to work (untested) |
| Pico 4 Ultra | Not available (see below) | Expected to work (untested; hand-tracking extension coverage not checked) |
| Other OpenXR headsets with hand tracking | Not available | Expected to work (untested) |
| Android XR display glasses (projected from a phone) | Not supported (no spatial core) | Not supported |

- **Kotlin on Quest and Pico.** The Kotlin libraries build on SceneCore and Compose for XR, which Android's Jetpack XR
  documentation lists for XR headsets and wired XR glasses, and on ARCore for Jetpack XR, which "currently only
  supports Android XR". That they do not run on Meta Quest or Pico is inferred from that documentation; it has not
  been tried on a Quest or a Pico. On those headsets use the Godot plugin.
- **Godot plugin.** Its tests run headless in CI and its rendering was checked on a desktop; it has not run on a
  device yet. What is verified and what is pending is listed in [Godot: verified and pending](docs/godot.md#verified-and-pending).
- A tier changes to **Tested** only after a run on that device, noted in the [changelog](CHANGELOG.md).
- Per-device values (display, input, our layout starting values), each with its source, are in the
  [device profiles](docs/spec/device-profiles.md).

## Quick start: a hand menu

```kotlin
val commands = listOf(
    XrCommand("Confirm", Icons.Rounded.Check, CommandStyle.FILLED) { confirm() },
    XrCommand("Next", Icons.Rounded.Refresh, CommandStyle.TONAL) { next() },
    XrCommand("Back", Icons.Rounded.Close, CommandStyle.TEXT) { back() },
)

// On a device: hands from ARCore for Jetpack XR, and device tracking for the head pose (the palm-up menu needs it).
// In debug builds you can swap in SimulatedHandSource.
val hands: HandSource = remember {
    ArCoreHandSource.enableDeviceTracking(session)
    ArCoreHandSource(session, hasPermission = { handTrackingGranted() })
}
val engine = remember { HandMenuEngine() }   // PalmUpConfig, PokeConfig, HandConstraintConfig are all tunable
var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }

LaunchedEffect(hands) {
    hands.start(this)
    hands.frames.collect { frame ->
        menu = engine.update(frame, commands.size, { commands[it].enabled }, metresPerDp = 0.000347f)
        menu.clicked?.let { commands[it].onClick() }
    }
}

// Draw it in a spatial panel placed at menu.pose (ActivitySpace, +Z facing the eye) while menu.shown:
XrThemeProvider(XrThemes.Mrtk3Style) {
    HandMenu(commands, menu.visuals)
}
```

The same `commands` list can feed `CommandDock(commands, cardWidth)` under a card, and your speech recognizer: match a
recognized phrase against `XrCommand.label`. `PresenterPolicy.decide(...)` picks the dock or the hand menu and falls
back to the dock when hand tracking is unavailable. The [sample app](sample/) shows all three.

Step by step, each with a check that it works: the [tutorials](docs/tutorials/README.md) (a hand menu, voice
commands, content on a wall, simulated hands and replay, a constrained grab with TalkBack announcements; and for
Godot, a button row, replay and a hand menu).

## Components

| Component | Description |
|---|---|
| `PressableButton` | Square button, icon above label; proximity glow, press depth, "heard" highlight, disabled state |
| `HandMenu` | Up to 8 buttons beside the raised palm, laid out by `HandMenuLayout` (the poke and far-select hit tests use the same numbers) |
| `NearMenu` | Floating menu with a grab bar and a pin switch: follows the wearer lazily or stays pinned |
| `XrDialog` | Title, body and up to three actions |
| `XrSlate`, `XrTooltip`, `XrPageDots` | Card surface, labelled callout, page indicator |
| `CommandDock`, `Dock`, `DockButton` | Fixed command bar under a card: equal-width slots, labels wrap but never shrink |
| `XrFocusList` | Commands as a vertical list for a touchpad or D-pad on screens with no hands and no spatial UI ([commands](docs/commands.md#focus-list)) |
| `XrFocusRow` | The same as a row of equal-width commands: left and right move, up and down leave the row ([commands](docs/commands.md#focus-row)) |
| `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrSlider`, `XrList`, `XrProgress` | Common controls for poke, far pointer, touch, voice and TalkBack ([controls](docs/controls.md)) |
| `XrToggleCollection` | One choice from several, segmented or radio, optionally none ([controls](docs/controls.md)) |
| `rememberXrFlick`, `XrList(flick = ...)` | Flick scrolling of lists by poke or far-pinch drags, with glide and spring back ([controls](docs/controls.md#flick-scrolling)) |
| `InteractionState` overloads | Every control above also takes one `InteractionState` (poke, hand ray, dwell, voice and touch merged); your own controls can use `InteractionRegistry` ([interaction state](docs/interaction-state.md)) |
| `XrAppBar` | An object's app bar under its bounds: Adjust / Done shows the bounds handles, optional Remove ([manipulation](docs/manipulation.md)) |
| `XrDwellRing` | Progress ring for head-gaze dwell ([dwell](docs/dwell.md)) |
| `XrDirectionalArrow` | Edge-of-view arrow pointing to an off-screen target ([solvers](docs/solvers.md)) |
| `XrHandCoach` | An animated hand looping a gesture (palm up, pinch, poke) with your hint, shown on first use or after idle by `HandCoachPolicy` ([hand coach](docs/hand-coach.md)) |
| `XrSayIt`, `XrHeardChip` | See-it-Say-it: the voice phrase above a hovered control; a chip confirming a heard command ([voice feedback](docs/voice-feedback.md)) |
| `XrSoundPlayer`, `XrAudioFeedback` | Hover, press, release and toggle sounds synthesised at runtime, plain or spatial ([audio](docs/audio.md)) |
| `XrDiagnosticsPanel`, `rememberXrDiagnostics` | Frame rate, frame time (mean, p95), heap and thermal status overlay ([diagnostics](docs/diagnostics.md)); allocation budgets in [performance](docs/performance.md) |
| `XrTheme`, `XrThemes.Additive`, `XrThemes.Mrtk3Style` | Theme tokens (colours, shapes, button metrics) and the Additive and MRTK3-style presets |
| `XrThemes.HighContrast`, `XrThemes.Passthrough` | High contrast (WCAG AAA text, thicker edges) and video see-through presets; see [themes](docs/themes.md) |
| `XrThemes.DisplayGlasses` | A display-glasses preset: opaque dark surfaces on transparent black, no outline; see [themes](docs/themes.md) |
| `XrMaterialTheme`, `toColorScheme`, `XrThemes.fromColorScheme` | One theme for Material 3 and toolkit components, and conversion both ways ([themes](docs/themes.md#material-3-and-display-glasses)) |
| Accessibility | TalkBack semantics on every component and a 48 dp minimum target size; see [accessibility](docs/accessibility.md) |
| `XrAnnouncer`, `XrAnnouncerHost` | TalkBack announcements for changes with no visible text (grabbed, released, placed), and how to describe 3D entities ([accessibility](docs/accessibility.md#3d-content)) |
| `Modifier.xrFocusState` | Keyboard, D-pad and touchpad focus as an `InteractionState`; the toolkit's buttons and controls show focus with an accent outline ([accessibility](docs/accessibility.md#keyboard-d-pad-and-touchpad)) |

The gallery above is the sample's first screen, rendered on the JVM by Robolectric
(`./gradlew :sample:testDebugUnitTest`). [The MRTK3-style preset on grey](docs/images/mrtk3-style-grey.png) shows how
much each plate fogs.

## Developing without a headset: the simulator

![Hand-menu demo: a simulated left palm raises the hand menu; the right index finger pokes it](docs/images/hand-menu-demo.png)

`SimulatedHandSource` implements the same `HandSource` interface as `ArCoreHandSource`:

```kotlin
val hands = SimulatedHandSource(headPose = { currentHeadPose() }, clock = SystemClock::uptimeMillis)
hands.palmUp(HandSide.LEFT)                     // open hand, palm toward the eye
hands.pointer(HandSide.RIGHT)                   // index finger out
hands.press(HandSide.RIGHT, buttonCentre, panelNormal)   // a full poke: approach, push in, release
```

- **Keyboard** (emulator): forward key-down events to `SimKeyboard.handle(keyCode, hands)`. H toggles palm up / away,
  J points, F aims a far ray and P toggles a pinch, the arrows and I / K / U / O move the fingertip, 0 hides both
  hands.
- **adb**: parse text with `SimCommand.parse("palm_up:left")` from a broadcast receiver in your debug build, then
  `apply(hands)`. The grammar is in [docs/sim.md](docs/sim.md).
- **Tests**: pass a virtual clock and step it; see `HandMenuEngineTest`.

## Sample app

`./gradlew :sample:installDebug`. It runs on any phone or emulator (API 30+), not only on XR devices:

Tabs, with the index that `--ei tab N` takes:

- **0 Gallery**: every component in both presets and every press state.
- **1 Hand menu**: the simulated hand driving the real engine, seen through a perspective view.
- **2 Voice**: one command list shown as a dock and a hand menu and run by voice (toolkit-voice with the platform
  `SpeechRecognizer`, or typed text when the device has none), with switches for spoken confirmations and interaction
  sounds. No backend is needed.
- **3 Controls**: toggle, checkbox, switch, slider, list and progress in each preset, operable by touch and by typed
  voice phrases.
- **4 Placement**: a near menu that follows and can be pinned, tap to place on simulated surfaces, world-locked content.
- **5 Far pinch**: a simulated hand's ray and pinch selecting buttons on a far panel and on the hand menu.
- **6 Themes**: the Additive, MRTK3-style, High-contrast, Passthrough and Display-glasses presets, and Material 3
  components beside the toolkit's.
- **7 Manipulation**: simulated hands grab, move and turn a cube, drag its bounds handles from the app bar's Adjust,
  and scale it with two hands; checkboxes switch manipulation constraints on ([manipulation](docs/manipulation.md)).
- **8 Replay**: a bundled text recording (palm up, then a poke) read from the sample's assets and replayed on loop by a
  `RecordedHandSource` through the hand menu; adb commands record and replay your own takes
  ([recording](docs/recording.md)).
- **9 Solvers**: constant view size, the directional arrow, surface magnetism and a dwell ring on simulated heads,
  and a Chained view (follow, snap to a wall, face the user).
- **10 Own controls**: controls the app draws itself, fed by an `InteractionRegistry` from a fingertip, a hand ray and
  a spoken command; say or type a control's name and `VoiceCommands.reportHeardTo` lights its heard state.
- **11 Lists**: a toggle collection selected by a simulated ray, and a list flicked by a simulated drag.
- **12 Feedback**: the hand coach, See-it-Say-it hints and the heard chip.
- **13 Stick**: a pinch-drag stick (anchor, range, dead zone, cross cones) and a hold-to-confirm button, played by a
  scripted hand ([core](docs/core.md#pinch-drag-stick-tracking-grace-and-poke-or-pinch)).

The **Diagnostics** switch above the tabs draws the diagnostics overlay over any tab.

The Placement, Far pinch, Manipulation, Replay, Solvers, Own controls, Lists, Feedback and Stick screens play a loop on
their own, so they can be recorded hands-free.

On an Android XR device the sample also has a **Device** mode (the switch above the tabs): the Hand menu, Placement,
Far pinch, Manipulation and Solvers screens then run on the device's own hands, head pose, planes and anchors. Far
pinch plays its button sounds from the target panel, and Placement its confirm sound from the placed card, through
`SpatialSoundPlayer` (plain sounds where spatial audio is not available). See
[Testing on a device](#testing-on-a-device).

## Testing on a device

Before you start, read [Android XR gotchas](docs/android-xr-gotchas.md): panel corner rounding, Full Space render
scale, field of view and other things that only show up on real hardware.

The sample's Device mode exercises the toolkit on real input, so thresholds can be checked and tuned on the device you
ship on. It needs an Android XR device with hand tracking.

1. Install the sample next to your apps (`-r` replaces only the sample):
   ```bash
   ./gradlew :sample:assembleDebug
   adb install -r sample/build/outputs/apk/debug/sample-debug.apk
   adb shell am start -S -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 5   # 1 hand menu, 4 placement, 5 far pinch, 7 manipulation, 9 solvers
   ```
2. Device mode is the default when the device has the Android XR spatial API. Entering it asks for the hand-tracking,
   head-tracking and scene-understanding permissions (and only then). Add `--es mode simulated` to start in Simulated
   mode instead.
3. The line next to the switch says how hand tracking is doing: *Hand tracking OK*, *Hand tracking on, no hands seen*,
   or a reason (permission denied, not available), in which case the sample switches back to Simulated.

What each screen shows in Device mode:

| Screen | What to do | Toolkit parts |
|---|---|---|
| Far pinch | Point at the three-button panel right of the main panel with the system's cursor and pinch to select (**Recentre** puts it back there); **Input: toolkit ray** switches to the toolkit's own ray: pinch to press, release to select | `HandRay`, `PinchRecognizer`, `FarPointer` |
| Hand menu | Turn an open palm toward your eyes, poke the menu with the other index finger | `HandMenuEngine` (`PalmUpRecognizer`, `HandConstraintSolver`, `PokeStateMachine`) |
| Placement | The near menu starts pinned right of the main panel: unpin it, pin it and walk away from it (**Recentre** puts it back); **Place**, aim the right hand's ray (or your gaze) at a floor, table or wall, pinch or **Confirm**, then walk around the 3D model standing there (a glTF entity, a child of the anchor's Jetpack `AnchorSpace`; **Placing:** switches to a flat card); **Surface panel** shows a panel to drag onto a wall or table with the system's move gesture | `NearMenuPlacement`, `FollowSolver`, `TapToPlace`, `WorldLock`, `ArCoreWorldAnchors.anchorSpace`, SceneCore anchorable `MovableComponent` |
| Manipulation | Pinch the 3D model (a bench vice, a glTF entity) at arm's reach right of the main panel, or point at it with the system's cursor and pinch, then move your hand; pinch with both hands to scale; **Adjust** on the bar under it shows the handles round its bounds (drag a corner to scale, an edge to turn), **Reset** puts it back; buttons switch the constraints (vertical axis only, scale limits, face me) and **Show a panel card** switches to a flat card | `ObjectManipulator`, `BoundsControl`, `ModelBounds`, `TransformConstraints`, `XrAppBar`, `AppBarPlacement` |
| Solvers | Look at a floor, table or wall: the 3D model snaps there, standing on floors and tables, and the label above it keeps its apparent size; press **Hold**, look away, and follow the arrow back; look at one of the three buttons right of the main panel for a second to select it (the label waits while you look at the main panel) | `SurfaceMagnetism`, `ConstantViewSize`, `DirectionalIndicator`, `XrDirectionalArrow`, `HeadGazeDwell`, `XrDwellRing`, `ArCoreWorldAnchors` |

Every Device screen lists its live values on the main panel and on a readout panel beside it: which hands
are tracked, the palm-to-eye angle and the open-hand distance, the poke depth, the pinch distance, the ray, the hit,
the plane hit and the anchor's tracking. The same lines go to logcat once a second:

```bash
adb logcat -s XrToolkitHands XrToolkitAnchors
```

Compare them with the thresholds printed next to each value (the config defaults) and tune the matching config class
(`PalmUpConfig`, `PokeConfig`, `PinchConfig`, `HandRayConfig`, `FollowConfig`, `TapToPlaceConfig`, `WorldLockConfig`)
in your app.

The far panel and the hand menu are toolkit targets: the sample ignores the system's own pointer on them, so a button
fires once, from the toolkit (see [far interaction](docs/far-interaction.md#one-activation-per-button)). The near menu
uses the system's pointer as usual.

On a headset Device mode makes the main panel at least 0.85 m by 0.53 m (about 1.5 m wide as drawn on an XREAL Aura,
inside its view) and lays it out about 1100 dp wide, drawing text and targets larger to fill it (1.3 times there); the tabs are a rail on the left and each tab scrolls. Every secondary panel (the far panel, the near menu, the
card, the dwell buttons, the readout) starts beside the main panel, never in front of it, and goes away when you leave
its tab. To switch tabs from a computer while the sample runs, send the same `am start` without `-S`.

## Roadmap

Feedback decides the order.

**New in 0.14** (see the [changelog](CHANGELOG.md)): the game kit. No breaking changes.

- The optional game kit (`toolkit-kit-game`, on `toolkit-core` only): each stick axis with its own travel, dead zone,
  cross cone and expo (`AxisShape`, `StickShaping`), and two-hand "mode 2" flight sticks on `PinchDragStick`
  (`FlightSticks`, preset `Mode2Hands`, starting points to tune on a device) that allocate nothing per frame
  ([toolkit-kit-game](docs/kit-game.md)). The shared conformance subject `flight-sticks` holds Kotlin and C# to the
  same results.
- Godot plugin 0.9: the same stick logic in C# and the node `XrFlightSticks`, a console whose slots change role
  (`XrConsole`), synthesised cues (`XrGameCues`), feedback by vibration or sound (`XrFeedback`) and the radial menu
  (`XrRadialMenu`), moved from the godot-arcade example ([Godot game kit](docs/godot-game.md)). Also `XrSession` to set
  up the XR session ([session set-up](docs/godot.md#session-set-up)), `XrText.MissingGlyphs` with the debug-only
  `XrDeviceCheck`, and timed messages in `XrMessageBar`.
- Tested in the JVM and .NET tests and in Godot headless on simulated hands; expected to work on devices, not yet
  tested on one.

**New in 0.13** (see the [changelog](CHANGELOG.md)): actions run only through the registry, and a rough cover check.

- **Breaking:** `XrAction.onInvoke` is internal, so app code can no longer run an action and skip its confirmation.
  When upgrading, run a `NONE` action through `XrActionRegistry.toCommand` and put `CONFIRM` and `HOLD` actions in a
  view the host shows ([toolkit-render](docs/render.md#actions)). A completed hold runs only a button of the view the
  host shows.
- A rough cover check in the geometry probe: given the head pose and the entities' fixes (`XrUiProbeScene`), it warns
  when a card may cover an entity (`probe.cover`), and the new rule `V-ANCHOR-001` reminds a view without an anchor
  that the scene has entities. Both are warnings; the check is conservative and approximate, with no precision
  claims ([the cover check](docs/render.md#the-cover-check)).
- The agent skill's new hard rules: UI never covers the equipment it refers to, every consequential action has a
  registered name, and actions run only through the host; `scripts/check-action-calls.py` checks the repository.
- Godot plugin 0.8: the same in C#. **Breaking:** `XrAction.OnInvoke` and the host state's `Tap`, `Held`,
  `SetToggle`, `ConfirmPending` and `AccessibilityActions` are internal and `XrActionCall` can no longer be made by
  app code; run a `None` action through `registry.ToCommand(id, label)` ([Godot](docs/godot.md)).
- Tested on the emulator, in the JVM and .NET tests and in Godot headless; expected to work on devices, not yet
  tested on one.

**New in 0.12** (see the [changelog](CHANGELOG.md)): generated views. 0.11 was never released.

- 0.12.1: the wearer confirms an action by the name the app registered for it, not by a label the view wrote. Under
  `IndustrialGlasses@1` a view with a consequential button whose action has no name is refused (`V-ACT-004`); when
  upgrading, add one argument per consequential action: `XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { ... }`
  ([toolkit-render](docs/render.md)). Also the rule profile `MixedRealityGame@1`, an alert tone for
  `XrDirectionalArrow` and the [godot-arcade example](examples/godot-arcade/README.md). Godot plugin 0.7.1: the same
  names and rule, the view transition, the probe's card checks, head-gaze dwell, key focus, the screen reader's two
  steps, scrolling lists, the agent tool schemas and a fix for a crash at exit; expected to work, untested on a
  device.
- [UI descriptions](docs/spec/ui.md) (`toolkit-spec`): a view as JSON that an AI can write and a program can check
  before anything is shown, with [rule and device profiles](docs/spec/validation.md), a validator and five built-in
  [device profiles](docs/spec/device-profiles.md).
- The renderer (`toolkit-render`): `XrUiHost` shows a view that passed the checks with the toolkit's components, runs
  only registered actions (a consequential one only after a hold), puts cards at their slots' poses and switches views
  without a stray press ([toolkit-render](docs/render.md)).
- The optional industrial kit (`toolkit-kit-industrial`): a trend readable on glasses, a part highlight, the app's
  cutaway model, a voice field and a manually read number ([toolkit-kit-industrial](docs/kit-industrial.md)).
- UI [anchored to an entity](docs/entity-anchoring.md), [context inputs](docs/context-inputs.md) and
  [agent tool schemas](docs/spec/agent-tools.md). Overlays only show roughly where an entity is: no precision claims.
- The [pump-alarm example](examples/pump-alarm/README.md): generated views on synthetic data.
- Tested on the emulator; expected to work on Android XR devices, not yet tested on one.
- Godot plugin 0.7 (0.6 was never released): the parser and validator of UI descriptions with the same issues,
  findings and report hash, the built-in device profiles, slot poses, a renderer (`XrUiHost`, core nodes only),
  anchoring to an entity and the context inputs ([Godot](docs/godot.md)); expected to work, untested on a device.

**New in 0.10** (see the [changelog](CHANGELOG.md)): one pointer on a device.

- 0.10.1: bounds handles are easy to take from afar: `BoundsControl.farRadiusDeg` reaches a handle within an angle of
  the ray, and the sample keeps its handles about 2 degrees wide with a larger hit area
  ([manipulation: handles from afar](docs/manipulation.md#grabbing)).

- `ObjectManipulator.systemRay` (`SystemRayInput`): on Android XR the system's own cursor, the one the wearer aims with
  on panels, grabs 3D models from afar, from the events of the model's `InteractableComponent`. The toolkit's own
  hand ray, which points slightly elsewhere, no longer grabs or marks the model, so there is one ray and one cursor
  ([manipulation: the system's pointer](docs/manipulation.md#the-systems-pointer)). Kotlin only: Godot's OpenXR has no
  system cursor on an app's 3D content.

**New in 0.9**: steadier grabs and 3D objects that are easy to point at.

- 0.9.1 (with Godot plugin 0.5.1): a far pinch grabs the object the ray was on while the fingers were open, even when
  closing them moves the ray off it (`ObjectManipulator.farGrabGraceMs`, on by default;
  [how a far grab starts](docs/manipulation.md#how-a-far-grab-starts)).
- `ObjectManipulator.smoothing` (`ManipulationSmoothing`): a One-Euro filter on the held object's position, rotation
  and two-handed scale, and a short tracking-loss grace, for real hand tracking ([manipulation: smoothing](docs/manipulation.md#smoothing)).
- `ObjectManipulator.rayPaddingDeg` and `rayHit`: a small or far 3D object is hit when the ray passes just beside it,
  and arbitration compares objects and panels by the same test ([pointing at 3D objects](docs/manipulation.md#pointing-at-3d-objects)).
- `ArCoreHandSource.enableDeviceTracking`: the head pose the palm-up menu needs, in one call
  ([gotcha](docs/android-xr-gotchas.md#no-head-pose-without-device-tracking)).
- Godot plugin 0.5: `Smooth`, `Smoothing` and `RayPaddingDeg` on `XrObjectManipulator`, with the same semantics.

**New in 0.8**: a panel's frame as the wearer sees it.

- `RenderedPanelProbe` and `RenderedPanel`: where a panel is drawn and how large, including the scale Android XR
  applies in Full Space (about 1.75 times on the emulator and an XREAL Aura), for placing content beside it and sizing
  it in drawn metres ([solvers: beside a panel](docs/solvers.md#beside-a-panel)). The sample's Device mode uses them.

**New in 0.7**: 3D models.

- `ModelBounds` and `GltfModelEntity.modelBounds()`: manipulate, bound and place a glTF model whose origin is not the
  centre of its bounds (`applyManipulation(transform, bounds)`).
- The sample's Device mode manipulates, places and snaps a real 3D model (a CC0 bench vice) with bounds handles round
  it, instead of a flat card.
- `PinchDragStick.followHand` (and `FollowHand` in Godot plugin 0.4): the stick's centre trails a hand that moves
  past full deflection.

**New in 0.6**: Godot parity and finer focus.

- 0.6.1 (with Godot plugin 0.3.1): bounds handles grab the handle under the ray at any scale, and the sample's
  Device-mode panels are no longer cut off on a headset (square panel corners, the grab card scaled about its centre)
  and all of a tab's panels fit in the glasses' view.
- `XrFocusRow`, the horizontal focus list, for a row of commands on a D-pad or touchpad; `XrSlider` takes focus and
  moves with left and right.
- Equal lists no longer recompose `HandMenu` and the other components; `XrDialog` takes an `InteractionState` per
  action.
- The agent skill is complete on its own (project setup, versions, a test that pokes a hand-menu button), and CI checks
  that it names only public API.
- Godot plugin 0.3: object manipulation (near, far, two hands, bounds handles), manipulation constraints and the app
  bar; input modality tracking and `InputArbiter`, with conformance cases shared with Kotlin.

**New in 0.5**: performance, constraints, input modality, focus lists and
tutorials.

- Allocation budgets for every per-frame path, held by unit tests, and fewer allocations per frame
  ([performance](docs/performance.md)).
- Manipulation constraints (move and rotation axes, face the user, fixed distance, fixed rotation) and solver chaining.
- Input modality tracking with names after the Android XR Interaction Framework, and `InputArbiter` so one hand drives
  one engine at a time.
- `XrFocusList` and `Presenter.FOCUS_LIST` for commands on non-spatial screens (D-pad and touchpad).
- `XrAnnouncer` for TalkBack announcements, and how to describe 3D content.
- Step-by-step [tutorials](docs/tutorials/) whose code is checked against the sources.
- Godot plugin 0.2: the palm-up hand menu, far pointing, solvers and solver chaining, voice commands from the app's
  transcripts.

**New in 0.4**: alignment with Google's XR libraries, and a Godot plugin.

- Theme interop with Material 3 (`XrTheme.toColorScheme()`, `XrThemes.fromColorScheme`, `XrMaterialTheme`) and an
  `XrThemes.DisplayGlasses` preset in a style close to Jetpack Compose Glimmer.
- Keyboard, D-pad and touchpad focus is visible on buttons, the dock and controls (`InteractorKind.FOCUS`).
- A pinch-drag stick, tracking-loss grace, poke-or-pinch buttons and hold to confirm.
- A [versioned spec](docs/spec/) for the recording format and default thresholds, and [conformance fixtures](conformance/)
  shared with the Godot plugin.
- A [starter template](templates/starter/), `AGENTS.md` for contributors' AI coding assistants and a
  [skill](skills/datamesh-xr-toolkit/SKILL.md) for app developers' assistants.

**New in 0.3**: a clear split with Jetpack XR, so the toolkit adds only what the
platform lacks.

- Placement: tap to place decides where; the content is rendered on Jetpack XR's anchor (`ArCoreWorldAnchors.anchorSpace`).
  Panels on real surfaces use Jetpack XR's anchorable placement; [placement](docs/placement.md) says when to use which.
- Hand menu: options to stay clear of the system's palm-and-pinch gesture (one hand only, hide while pinching).
- `EyeGazeSource` for dwell and the interaction state, falling back to head gaze.
- Toolchain: Compose 1.13 (BOM 2026.12), Android Gradle Plugin 9, `compileSdk` 37.1, Kotlin 2.2.

**New in 0.2**: a shared interaction state (`InteractionState`, `InteractionRegistry`); hand recording and replay;
head-gaze dwell; hand coach, "Say 'X'" hints, a "Heard: X" chip, synthesised audio and optional spoken confirmations;
constant view size, a directional indicator and surface magnetism; object manipulation with bounds handles and an app
bar; a toggle collection and flick scrolling; a diagnostics overlay.

Everything is verified with unit tests and the simulator; thresholds still need tuning on devices.

**Next**

- Tune the default thresholds on devices (palm up, poke, pinch, dwell, follow) and publish the values.
- An ARCore for Jetpack XR eye-tracking adapter for `EyeGazeSource` (`Eye`, permission-gated), after checking it on a
  device with eye tracking.
- Follow: delegate `FollowSolver` to Compose for XR's follow (`Subspace(follow = ...)`) once it is no longer
  experimental.
- Panels: switch the docs and sample to Compose for XR's `SubspaceModifier.anchorable` once it is public.
- Remove empty anchor spaces once SceneCore offers a public way to dispose of entities.

**Later, on demand**

- Controllers.
- 3D callout lines from a card to a point on a physical object.
- A tri-state (mixed) checkbox, for a parent option over a group of checkboxes.

**Not planned**

- Data binding or a view-model framework: use Compose state and your own architecture.
- A custom keyboard: the system keyboard and voice input cover text entry.
- Teleport and boundary systems: Android XR is room scale, and the system owns the boundary.
- Spatial mesh access, until the platform offers an API for it.
- Editor tooling (inspectors, scene editors, profiles): the toolkit is configured in code.
- Unity-specific features such as MRTK's shaders and materials.

## Contributing

Maintained by DataMesh; see [MAINTAINERS.md](MAINTAINERS.md).

See [CONTRIBUTING.md](CONTRIBUTING.md), and [AGENTS.md](AGENTS.md) for AI coding assistants. Commits need a DCO
sign-off (`git commit -s`). Please read the [Code of Conduct](CODE_OF_CONDUCT.md), and report security issues
privately as described in [SECURITY.md](SECURITY.md).

## License

Apache License 2.0, see [LICENSE](LICENSE). Some files adapt logic from MRTK3 (BSD 3-Clause); [NOTICE](NOTICE) lists
them. "MRTK" is a trademark of Microsoft Corporation. This project is not affiliated with or endorsed by Microsoft.
