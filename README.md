# DataMesh XR Toolkit

Interaction and UI building blocks for **native Android XR apps** (Kotlin, Jetpack Compose, Jetpack XR): hand input
and gesture recognizers (palm up, poke, far pinch), placement (follow, pin, world anchors, tap to place), a hand menu,
pressable buttons, controls, near menus, dialogs, a pluggable voice layer and themes, plus a hand simulator so all of
it can be developed and tested without a headset. The design is inspired by
[MRTK3](https://github.com/MixedRealityToolkit/MixedRealityToolkit-Unity).

> **Status: 0.1 (pre-release).** The API may change between 0.x versions. Default thresholds are starting points:
> tune them on your device.

![Component gallery: the Additive and MRTK3-style presets side by side](docs/images/gallery.png)

## Why

Jetpack XR provides the low-level pieces (panels, 3D entities, hand joints, anchors) but not interaction components.
This toolkit fills that layer, with three priorities:

1. **Voice first.** Define a command once (`XrCommand`) and it is available as a dock button, a hand-menu button and a
   voice phrase (its label). Hiding a presenter never silences a command.
2. **Presets for optical see-through displays.** On additive displays black is transparent and light is the ink. The
   **Additive** preset (near-black fills, luminous edges, bright text, one pale accent) works there out of the box.
   An **MRTK3-style** preset is included, retuned so it does not fog.
3. **Testable, with a simulator.** Recognizers and solvers are pure Kotlin with unit tests. `SimulatedHandSource`
   produces palm-up, pointing and poke gestures that the Android XR emulator cannot, driven from code, the keyboard
   or adb.

### Scope

- Android XR only (Jetpack XR 1.0, `minSdk` 30). No Unity, Godot or other platforms.
- Input the system already provides, such as ray and pinch on 2D panels, is not re-implemented. The toolkit adds what
  the system lacks: palm-up hand menus, fingertip poke, far pinch on targets the toolkit hit-tests itself (see
  [far interaction](docs/far-interaction.md) for the boundary), solvers and voice-first commands.
- Not a port of MRTK3. There is no keyboard, profiler or editor tooling.

## Install

The toolkit is published to [Maven Central](https://central.sonatype.com/namespace/com.datamesh.xr) as
`com.datamesh.xr:<module>:<version>`. Make sure `mavenCentral()` is in your repositories (it is by default in new
Android projects), then add the modules you need:

```kotlin
// app/build.gradle.kts
dependencies {
    val xrToolkit = "0.1.1"
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // brings commands, solvers, core
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands, debug only
}
```

Every release is also available from [JitPack](https://jitpack.io) as
`com.github.DataMeshAI.datamesh-xr-toolkit:<module>:<tag>` (add `maven("https://jitpack.io")` to your repositories).

| Module | What it contains | Depends on |
|---|---|---|
| [`toolkit-core`](docs/core.md) | Hand input (`HandSource`, `ArCoreHandSource`), recognizers (palm up, pinch, poke), [far pointing](docs/far-interaction.md) (`HandRay`, `FarPointer`), vector maths | Jetpack XR ARCore |
| [`toolkit-solvers`](docs/solvers.md) | Hand constraint, head follow, near-menu follow and pin, tap to place, world anchors ([placement](docs/placement.md)), panel-attached placement, panel frames | core |
| [`toolkit-commands`](docs/commands.md) | `XrCommand`, presenter policy, `HandMenuEngine` (poke, optional far select), hand-menu and dock layout | core, solvers |
| [`toolkit-ui`](docs/ui.md) | Compose components and themes | commands |
| [`toolkit-voice`](docs/voice.md) | `SpeechEngine` interface, platform recognizer adapter, `CommandMatcher`, `VoiceCommands` | commands |
| [`toolkit-voice-vosk`](docs/voice.md#vosk-offline) | Optional Vosk offline recognizer (brings Vosk's native libraries) | voice |
| [`toolkit-sim`](docs/sim.md) | Simulated hands (palm up, poke, aim and pinch), keyboard and adb control, debug overlay (**debug builds only**) | core |

## Quick start: a hand menu

```kotlin
val commands = listOf(
    XrCommand("Confirm", Icons.Rounded.Check, CommandStyle.FILLED) { confirm() },
    XrCommand("Next", Icons.Rounded.Refresh, CommandStyle.TONAL) { next() },
    XrCommand("Back", Icons.Rounded.Close, CommandStyle.TEXT) { back() },
)

// On a device: hands from ARCore for Jetpack XR. In debug builds you can swap in SimulatedHandSource.
val hands: HandSource = remember { ArCoreHandSource(session, hasPermission = { handTrackingGranted() }) }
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

## Components

| Component | Description |
|---|---|
| `PressableButton` | Square button, icon above label; proximity glow, press depth, "heard" highlight, disabled state |
| `HandMenu` | Up to 8 buttons beside the raised palm, laid out by `HandMenuLayout` (the poke and far-select hit tests use the same numbers) |
| `NearMenu` | Floating menu with a grab bar and a pin switch: follows the wearer lazily or stays pinned |
| `XrDialog` | Title, body and up to three actions |
| `XrSlate`, `XrTooltip`, `XrPageDots` | Card surface, labelled callout, page indicator |
| `CommandDock`, `Dock`, `DockButton` | Fixed command bar under a card: equal-width slots, labels wrap but never shrink |
| `XrToggleButton`, `XrCheckbox`, `XrSwitch`, `XrSlider`, `XrList`, `XrProgress` | Common controls for poke, far pointer, touch, voice and TalkBack ([controls](docs/controls.md)) |
| `XrTheme`, `XrThemes.Additive`, `XrThemes.Mrtk3Style` | Theme tokens (colours, shapes, button metrics) and the Additive and MRTK3-style presets |
| `XrThemes.HighContrast`, `XrThemes.Passthrough` | High contrast (WCAG AAA text, thicker edges) and video see-through presets; see [themes](docs/themes.md) |
| Accessibility | TalkBack semantics on every component and a 48 dp minimum target size; see [accessibility](docs/accessibility.md) |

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

- **Gallery**: every component in both presets and every press state.
- **Hand menu**: the simulated hand driving the real engine, seen through a perspective view.
- **Voice**: one command list shown as a dock and a hand menu and run by voice (toolkit-voice with the platform
  `SpeechRecognizer`, or typed text when the device has none). No backend is needed.
- **Placement**: a near menu that follows and can be pinned, tap to place on simulated surfaces, world-locked content.
- **Far pinch**: a simulated hand's ray and pinch selecting buttons on a far panel and on the hand menu.
- **Themes**: the Additive, MRTK3-style, High-contrast and Passthrough presets side by side.
- **Controls**: toggle, checkbox, switch, slider, list and progress in each preset, operable by touch and by typed
  voice phrases.

The Placement and Far pinch screens play a loop on their own, so they can be recorded hands-free.

On an Android XR device the sample also has a **Device** mode (the switch above the tabs): the Hand menu, Placement and
Far pinch screens then run on the device's own hands, head pose, planes and anchors. See
[Testing on a device](#testing-on-a-device).

## Testing on a device

The sample's Device mode exercises the toolkit on real input, so thresholds can be checked and tuned on the device you
ship on. It needs an Android XR device with hand tracking.

1. Install the sample next to your apps (`-r` replaces only the sample):
   ```bash
   ./gradlew :sample:assembleDebug
   adb install -r sample/build/outputs/apk/debug/sample-debug.apk
   adb shell am start -S -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 5   # 1 hand menu, 4 placement, 5 far pinch
   ```
2. Device mode is the default when the device has the Android XR spatial API. Entering it asks for the hand-tracking,
   head-tracking and scene-understanding permissions (and only then). Add `--es mode simulated` to start in Simulated
   mode instead.
3. The line next to the switch says how hand tracking is doing: *Hand tracking OK*, *Hand tracking on, no hands seen*,
   or a reason (permission denied, not available), in which case the sample switches back to Simulated.

What each screen shows in Device mode:

| Screen | What to do | Toolkit parts |
|---|---|---|
| Far pinch | Point at the three-button panel about 1.5 m ahead (**Recentre** puts it in front of you again), pinch to press, release to select | `HandRay`, `PinchRecognizer`, `FarPointer` |
| Hand menu | Turn an open palm toward your eyes, poke the menu with the other index finger | `HandMenuEngine` (`PalmUpRecognizer`, `HandConstraintSolver`, `PokeStateMachine`) |
| Placement | Pin and unpin the near menu and walk away from it; **Place**, aim the right hand's ray (or your gaze) at a floor, table or wall, pinch or **Confirm**, then walk around the card | `NearMenuPlacement`, `FollowSolver`, `TapToPlace`, `WorldLock`, `ArCoreWorldAnchors` |

Every Device screen lists its live values on the main panel and on a small panel that follows your head: which hands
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

## Roadmap

Feedback decides the order.

**Done since 0.1** (in [Unreleased](CHANGELOG.md)): far pinch, near-menu pin and follow, world anchors and tap to
place, toggle / checkbox / switch / slider / list / progress controls, the pluggable voice layer (with an optional
Vosk engine), TalkBack semantics and minimum target sizes, and the High-contrast and Passthrough presets. All of it
is verified with unit tests and the simulator; thresholds still need tuning on devices.

**Later, on demand**

- 3D object manipulation (bounds control, grab and move) for SceneCore entities.
- Surface magnetism (snap to ARCore planes) and directional indicators for off-screen targets.
- Eye tracking, once Android XR exposes it.
- Controllers.
- 3D callout lines from a card to a point on a physical object.
- A tri-state (mixed) checkbox, for a parent option over a group of checkboxes.

## Contributing

Maintained by DataMesh; see [MAINTAINERS.md](MAINTAINERS.md).

See [CONTRIBUTING.md](CONTRIBUTING.md). Commits need a DCO sign-off (`git commit -s`). Please read the
[Code of Conduct](CODE_OF_CONDUCT.md), and report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

Apache License 2.0, see [LICENSE](LICENSE). Some files adapt logic from MRTK3 (BSD 3-Clause); [NOTICE](NOTICE) lists
them. "MRTK" is a trademark of Microsoft Corporation. This project is not affiliated with or endorsed by Microsoft.
