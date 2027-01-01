# Where each topic is documented

The toolkit's docs live in the repository and are the source of truth; this page only points at them. Base URL:
`https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/`. If you have the toolkit's source, read the same files
under `docs/` locally; every public symbol also has KDoc.

| Task | Read | Key types |
|---|---|---|
| Install, modules, component list | [README: Install](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/README.md#install), [Components](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/README.md#components) | |
| Hands on a device, frames and conventions | [core](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/core.md#hand-sources) | `HandSource`, `ArCoreHandSource`, `NoHandSource`, `HandsFrame` |
| Commands, the dock or hand menu choice, hand menu logic | [commands](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/commands.md) | `XrCommand`, `PresenterPolicy`, `HandMenuEngine` |
| The system's palm gesture and the hand menu | [commands: system gestures](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/commands.md#system-gestures) | `PalmUpConfig.dwellMs`, `HandMenuEngine.menuSides`, `HandMenuEngine.pinchSuppressM` |
| Far pinch, and what the system already handles | [far interaction](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/far-interaction.md) | `HandRay`, `FarPointer`, `FarTarget` |
| Components | [ui](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/ui.md), [controls](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/controls.md) | `PressableButton`, `HandMenu`, `CommandDock`, `XrSlate`, `XrDialog`, `XrSwitch`, `XrSlider`, `XrList` |
| Which input the user is on (hand, controller, mouse, focus, voice); presenters that follow it | [input modality](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/input-modality.md) | `InputModalityTracker`, `InputModality`, `toInputModality()` |
| One state for poke, ray, dwell, voice and touch; your own controls | [interaction state](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/interaction-state.md) | `InteractionState`, `InteractionRegistry` |
| Themes and contrast on see-through displays | [themes](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/themes.md), [accessibility](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/accessibility.md) | `XrThemeProvider`, `XrThemes`, `LocalXrTheme`, `Modifier.xrScrim` |
| Speech to commands, spoken confirmations | [voice](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/voice.md) | `SystemSpeechEngine`, `CommandMatcher`, `VoiceCommands`, `PushToTalk` and `ContinuousListening` (newer than 0.14.0) |
| "Say it" hints, the heard chip | [voice feedback](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/voice-feedback.md) | `XrSayIt`, `XrHeardChip` |
| Follow, pin, anchors, tap to place | [placement](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/placement.md), [solvers](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/solvers.md) | `NearMenuPlacement`, `TapToPlace`, `ArCoreWorldAnchors` |
| Grab, move, turn, scale, bounds handles | [manipulation](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/manipulation.md) | `ObjectManipulator`, `BoundsControl`, `XrAppBar` |
| Steady grabs on real hands, small or far 3D objects easy to point at, the system's cursor on a model | [manipulation: smoothing](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/manipulation.md#smoothing), [pointing at 3D objects](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/manipulation.md#pointing-at-3d-objects) | `ManipulationSmoothing`, `rayPaddingDeg`, `rayHit` |
| No head pose on a device (the hand menu never appears) | [gotchas: device tracking](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#no-head-pose-without-device-tracking) | `ArCoreHandSource.enableDeviceTracking` |
| Where to place content on a device (the eye), and the emulator's fixed head | [gotchas: place from the head pose](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#place-from-the-head-pose-not-the-main-panel), [the emulator's head](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#turning-things-to-face-the-emulators-head) | `HandsFrame.head` |
| An empty main panel behind spatial panels, sizing the main panel, the activity restarting on a resize | [gotchas: empty main panel](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#dont-leave-an-empty-main-panel), [restarts](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md#resizing-the-main-panel-can-restart-the-activity) | `RenderedPanel` |
| A glTF model whose origin is not its centre (manipulate, place) | [manipulation: 3D models](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/manipulation.md#3d-models) | `ModelBounds`, `modelBounds`, `applyManipulation` |
| Content beside a panel, the panel's size as the wearer sees it (Full Space draws it larger than it reports) | [solvers: beside a panel](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/solvers.md#beside-a-panel) | `RenderedPanelProbe`, `RenderedPanel` |
| Head-gaze dwell | [dwell](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/dwell.md) | `HeadGazeDwell`, `XrDwellRing` |
| Sounds | [audio](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/audio.md) | `XrAudioFeedback`, `rememberXrSoundPlayer` |
| First-use hints | [hand coach](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/hand-coach.md) | `XrHandCoach`, `HandCoachPolicy` |
| Frame rate and heap overlay | [diagnostics](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/diagnostics.md) | `XrDiagnosticsPanel` |
| Simulated hands, keyboard, adb grammar | [sim](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/sim.md) | `SimulatedHandSource`, `SimKeyboard`, `SimCommand` |
| Recording and replaying hands | [recording](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/recording.md) | `HandRecording`, `RecordedHandSource`, `SimRecordings` |
| Views as JSON that an AI writes and a program checks before they are shown (since 0.12): nodes, slots, data, actions, limits, parse issues | [UI description format](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/spec/ui.md) | `XrUiDoc`, `XrUi`, `XrUiParseResult`, `XrUiIssue` |
| Telling a program that generates views which nodes, actions and limits apply, and checking its views (since 0.12): JSON Schema tool definitions, with a tool that validates views | [Agent tool schemas](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/spec/agent-tools.md) | `XrToolSchema`, `XrToolAction`, `XrNodeCatalog`, `XrToolKit`, `XrToolKitNode` |
| Showing UI descriptions (since 0.12): registered actions, their confirmation and names, data, checks before a view is shown, slots, voice | [toolkit-render](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md) | `XrUiHost`, `rememberXrUiHost`, `XrUiHostContent`, `XrActionRegistry`, `XrAction`, `MutableXrUiData`, `XrUiCheck`, `XrUiPreDisplayCheck`, `XrUiProbe`, `XrUiProbeConfig`, `XrUiInput`, `XrUiTargetEngines`, `SimTargetSweep` |
| Pointing at one entity: highlight, arrow out of view, a card beside it; where cards go so they do not cover it; no precision claims | [anchor to an entity](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/entity-anchoring.md), [render: slot poses](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/render.md#slot-poses) | `EntityLocator`, `EntityFix`, `BesideAnchor`, `XrUiPlacement` |
| Industrial kit nodes (since 0.12): a trend readable on glasses, a part highlight, a cutaway model, a voice field, a manually read number; no precision claims | [toolkit-kit-industrial](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/kit-industrial.md) | `IndustrialKit`, `IndustrialTrend`, `MutableIndustrialTrendData`, `IndustrialCutaways`, `IndustrialScene` |
| Testing on a device | [README: Testing on a device](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/README.md#testing-on-a-device) | |
| Panels and input on real hardware: corner rounding, Full Space render scale, field of view, the system cursor | [Android XR gotchas](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/android-xr-gotchas.md) | |

## Tutorials

Step by step, each ending with a check a script can run ([index](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/README.md)):

| Tutorial | Done when |
|---|---|
| [K1: a hand menu](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/k1-hand-menu.md) | The starter's screenshot test renders the menu |
| [K2: voice commands](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/k2-voice-commands.md) | The starter's voice test passes |
| [K3: content on a wall](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/k3-content-on-a-wall.md) | The sample's wall placement test passes |
| [K4: simulated hands and replay](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/k4-simulated-hands-and-replay.md) | The starter's simulation and replay tests pass |
| [K5: a constrained grab that TalkBack hears](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/k5-constrained-grab.md) | The sample's constrained grab test passes |
| [G1: a row of buttons (Godot)](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/g1-button-row.md) | The headless demo and button tests pass |
| [G2: simulated hands and replay (Godot)](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/g2-simulated-hands-and-replay.md) | The headless replay test and the core tests pass |
| [G3: a hand menu (Godot)](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/g3-hand-menu.md) | The headless hand menu and demo tests pass |

## Working code to copy from

- The [sample app](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/sample): one screen per feature, each
  playing itself with simulated hands, plus a Device mode on Android XR (`DeviceXr.kt` creates the Jetpack XR session
  and the `ArCoreHandSource`).
- The [starter template](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/templates/starter): the smallest
  app with all of it wired.
