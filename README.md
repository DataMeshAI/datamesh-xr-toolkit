# DataMesh XR Toolkit

Interaction and UI building blocks for **native Android XR apps** (Kotlin, Jetpack Compose, Jetpack XR): hand input
and gesture recognizers, placement solvers, a hand menu, pressable buttons, near menus, dialogs and themes, plus a hand
simulator so all of it can be developed and tested without a headset. The design is inspired by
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
  the system lacks: palm-up hand menus, fingertip poke, solvers and voice-first commands.
- Not a port of MRTK3. There is no keyboard, profiler or editor tooling.

## Install

0.1 is distributed through [JitPack](https://jitpack.io). Add the repository:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

Then add the modules you need (the coordinates are `com.github.DataMeshAI.datamesh-xr-toolkit:<module>:<tag>`):

```kotlin
// app/build.gradle.kts
dependencies {
    val xrToolkit = "0.1.0"
    implementation("com.github.DataMeshAI.datamesh-xr-toolkit:toolkit-ui:$xrToolkit")      // brings commands, solvers, core
    debugImplementation("com.github.DataMeshAI.datamesh-xr-toolkit:toolkit-sim:$xrToolkit") // simulated hands, debug only
}
```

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
  J points, the arrows and I / K / U / O move the fingertip, 0 hides both hands.
- **adb**: parse text with `SimCommand.parse("palm_up:left")` from a broadcast receiver in your debug build, then
  `apply(hands)`. The grammar is in [docs/sim.md](docs/sim.md).
- **Tests**: pass a virtual clock and step it; see `HandMenuEngineTest`.

## Sample app

`./gradlew :sample:installDebug`. It runs on any phone or emulator (API 30+), not only on XR devices:

- **Gallery**: every component in both presets and every press state.
- **Hand menu**: the simulated hand driving the real engine, seen through a perspective view.
- **Voice**: one command list shown as a dock and a hand menu and run by voice (the platform `SpeechRecognizer`,
  or typed text when the device has none). No backend is needed.

## Roadmap

Planned for the releases after 0.1, in rough priority order. Feedback decides the order.

**Next**

- **Far pinch**: connect the existing pinch recognizer to the toolkit's own 3D elements and the hand menu. 2D panels
  keep the system's input.
- **Pin and anchor**: pin the near menu in space or let it follow; anchor content in the world with ARCore anchors;
  tap to place.
- **More controls**: toggle, checkbox, slider, scrolling list and progress bar, all usable by poke, pinch and voice.
- **Pluggable voice layer**: swap the recognition engine (platform `SpeechRecognizer`, an offline engine, or your own)
  behind one interface.
- **Accessibility**: TalkBack semantics, minimum target sizes and a high-contrast theme.
- **Theme presets**: separate additive (optical see-through) and passthrough presets, and easier custom themes.

**Later, on demand**

- 3D object manipulation (bounds control, grab and move) for SceneCore entities.
- Surface magnetism (snap to ARCore planes) and directional indicators for off-screen targets.
- Eye tracking, once Android XR exposes it.
- Controllers.
- 3D callout lines from a card to a point on a physical object.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Commits need a DCO sign-off (`git commit -s`). Please read the
[Code of Conduct](CODE_OF_CONDUCT.md), and report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

Apache License 2.0, see [LICENSE](LICENSE). Some files adapt logic from MRTK3 (BSD 3-Clause); [NOTICE](NOTICE) lists
them. "MRTK" is a trademark of Microsoft Corporation. This project is not affiliated with or endorsed by Microsoft.
