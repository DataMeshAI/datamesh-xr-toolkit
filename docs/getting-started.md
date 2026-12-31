# Getting started

## Install

The toolkit is published to [Maven Central](https://central.sonatype.com/artifact/com.datamesh.xr/toolkit-core) as
`com.datamesh.xr:<module>:<version>`. Make sure `mavenCentral()` is in your repositories (it is by default in new
Android projects), then add the modules you need, with the latest version from Maven Central or the
[README](https://github.com/DataMeshAI/datamesh-xr-toolkit#install):

```kotlin
// app/build.gradle.kts
dependencies {
    val xrToolkit = "<latest version>"
    implementation("com.datamesh.xr:toolkit-ui:$xrToolkit")      // brings commands, solvers, core
    debugImplementation("com.datamesh.xr:toolkit-sim:$xrToolkit") // simulated hands, debug only
}
```

To start a new app with a theme, commands, a dock, a hand menu, voice and simulated hands already wired, copy the
[starter template](../templates/starter/README.md). The [maintenance example](examples.md) shows an app an AI coding
agent built from the starter with the toolkit's skill. Every release is also available from [JitPack](https://jitpack.io)
as `com.github.DataMeshAI.datamesh-xr-toolkit:<module>:<tag>`.

| Module | What it contains | Depends on |
|---|---|---|
| [`toolkit-core`](core.md) | Hand input, recognizers (palm up, pinch, poke), far pointing, head-gaze dwell, a pinch-drag stick, tracking grace and poke-or-pinch buttons, interaction state, input modality, arbitration between engines, hand recording and replay, vector maths | Jetpack XR ARCore |
| [`toolkit-solvers`](solvers.md) | Hand constraint, head follow, near-menu follow and pin, tap to place, world anchors, constant view size, directional indicator, surface magnetism, solver chain, object manipulation | core |
| [`toolkit-commands`](commands.md) | `XrCommand`, presenter policy, `HandMenuEngine`, hand-menu and dock layout | core, solvers |
| [`toolkit-ui`](ui.md) | Compose components and themes, hand coach, voice hints, audio feedback, diagnostics overlay | commands |
| [`toolkit-render`](render.md) | The renderer of [UI descriptions](spec/ui.md): `XrUiHost`, `XrActionRegistry`, `XrUiData` | spec, ui |
| [`toolkit-voice`](voice.md) | `SpeechEngine`, platform recognizer adapter, `CommandMatcher`, `VoiceCommands`, spoken confirmations | commands |
| [`toolkit-kit-industrial`](kit-industrial.md) | Optional industrial kit for `toolkit-render`: trend, part highlight, cutaway, voice field, manual number | render, solvers, voice |
| [`toolkit-kit-game`](kit-game.md) | Optional game kit: per-axis stick shaping and two-hand flight sticks | core |
| [`toolkit-voice-vosk`](voice.md#vosk-offline) | Optional Vosk offline recognizer | voice |
| [`toolkit-sim`](sim.md) | Simulated hands, keyboard and adb control, recording and replay, debug overlay (**debug builds only**) | core |

## A hand menu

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

The same `commands` list can feed `CommandDock(commands, cardWidth)` under a card, and your speech recognizer.
`PresenterPolicy.decide(...)` picks the dock or the hand menu and falls back to the dock when hand tracking is
unavailable.

## Without a headset

`SimulatedHandSource` implements the same `HandSource` interface as `ArCoreHandSource`, driven from code, the
keyboard or adb text commands; see [toolkit-sim](sim.md) and [hand recording](recording.md). The sample app
(`./gradlew :sample:installDebug`) runs on any phone or emulator and plays every demo on simulated hands; the
[UX building blocks](gallery.md) are recorded from it.

## Next steps

- [Tutorials](tutorials/README.md): a hand menu, voice commands, content on a wall, simulated hands and replay, a
  constrained grab, and three for Godot.
- [Godot plugin](godot.md), if your app is built in Godot.
- Before a device: [Android XR gotchas](android-xr-gotchas.md), in particular placing content from the head pose and
  not leaving an empty main panel.
