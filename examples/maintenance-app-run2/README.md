# Maintenance app, run 2 (example)

A native Android XR maintenance app that an AI coding agent generated with DataMesh XR Toolkit 0.10.1 and the
toolkit's agent skill ([skills/datamesh-xr-toolkit](../../skills/datamesh-xr-toolkit/SKILL.md)), from the same prompt
as the first example, [maintenance-app](../maintenance-app/README.md) (run 1, at 0.8.0). It is kept here to show
what the agent does with the current skill, and so anyone can reproduce it, read the code and run it. The code is
the agent's; changes made by hand are listed below.

**Known issue, kept as generated:** the Listen switch shows the recognizer's state (`SpeechState.LISTENING`), so it turns itself off after every phrase; new apps should bind it to [`ContinuousListening`](../../docs/voice.md#keeping-a-listen-switch-on), as the starter template now does.

## How it was made

**Starting point.** A copy of [templates/starter](../../templates/starter/README.md) at toolkit 0.10.1, renamed with
`./scripts/new-app.sh com.example.maintenance "Maintenance"`. The starter already has the Confirm, Next and Back
commands, a dock, a palm-up hand menu, voice, debug-only simulated hands and a screenshot test. Before the session the
skill was copied into the project, where the agent reads skills, and the sample app's CC0 model `bench_vice.glb` was
copied to `app/src/main/assets/models/` (see [NOTICE](../../NOTICE)). The toolkit came from Maven Central, 0.10.1.

**The prompt**, typed as is (the same as run 1):

> Build a native Android XR maintenance app using DataMesh XR Toolkit. Load a 3D mechanical assembly, add a palm-up
> menu with Next, Back and Confirm commands, support voice input, and write a simulated-hand test for the Confirm
> button.

The agent could edit files and run Gradle in the project; anything else needed an approval. In about 12 minutes it
wrote the procedure, the vice in Full Space, the palm-up menu in its own panel at the palm, voice, and a simulated-hand
test for Confirm. Without being asked, it applied the skill's device advice: it turns Jetpack XR device tracking on
(`ArCoreHandSource.enableDeviceTracking`), asks for the hand- and head-tracking permissions, and places the vice
0.6 m from the eye, the eye taken once. On the Android XR emulator the simulated poke on Confirm moved to the next
step. The prompt did not ask for grabbing, and the agent left it out.

**Follow-up prompts**, in order:

1. During the first prompt the agent asked to list the directory above the project. That was declined, with:
   "Please stay inside this project directory. Use the skill, the toolkit's docs on GitHub, and the Gradle cache if
   you need the 0.10.1 jars."
2. "Nice. Next: let me grab, move and two-hand scale the bench vice, and in debug builds use the device's hands unless
   the app is launched with --ez sim true, so the debug build also works on a headset. I tried it on the Android XR
   emulator (screenshot and logcat in app/build/emulator/): after palm_up:left the hand menu is nowhere in view, and
   the vice is tiny, high above the card. With simulated hands, please keep the card, the hand menu and the vice in
   view on the emulator, show small fingertip markers, put an adb sequence for grabbing and for two-hand scaling in
   the README, and add a test for the two-hand scale."

For the grab, the agent used the skill's real-device setup on its own: the vice's `ObjectManipulator` gets
`ManipulationSmoothing()` and `rayPaddingDeg = 1.5f` with real hands, and the vice a `SystemRayInput` with its
`InteractableComponent`, so the system's cursor grabs it from afar. The agent had no adb access; the emulator
screenshot and logcat were made outside the session. The two prompts took about 26 minutes of agent time.

**Manual changes.**

- `MaintenanceApp.kt`: with the device's hands, the vice is placed from the device's head pose.
- `DevicePanel.kt` (new) and `MaintenanceApp.kt`: with the device's hands, the main panel is sized to the card once.
- `AndroidManifest.xml`: `configChanges` on the activity, so resizing the main panel does not restart it.
- `DevicePanel.kt` and `AssemblyModel.kt`: with the device's hands, the head is read and the panel sized only once the
  app is in Full Space.
- `app/src/testDebug/.../scratch/ProbeTest.kt`, an empty scratch file the agent asked to have deleted, is not included.
- The template's "Start a project" section at the top of this README was replaced by this introduction.

## Run 1 (0.8.0)

The first example, [maintenance-app](../maintenance-app/README.md), was generated from the same prompt at toolkit
0.8.0. It needed three follow-up prompts, two of them to fix the layout on the emulator, and then three fixes by hand
on an XREAL Aura:

- The palm-up menu never appeared with real hands: the app did not turn on device tracking, so there was no head
  pose.
- The vice could not be grabbed: it sat beside the main panel, about 1.7 m away, and nothing showed where the hand's
  ray pointed.
- Once moved within reach, the vice followed the head until it was grabbed, because the eye was read every frame.

These lessons went into the toolkit and the skill: toolkit 0.9 added `ArCoreHandSource.enableDeviceTracking` and
`ManipulationSmoothing`, 0.10 let the system's cursor grab SceneCore models (`SystemRayInput`), and the skill gained
an "On a real device" section (device tracking, arm's reach with the eye taken once, one pointer, smoothing). Run 1
was later upgraded to 0.10.1 by hand; its README lists the follow-up prompts and every change.

## The app

A native Android XR maintenance app on [DataMesh XR Toolkit](https://github.com/DataMeshAI/datamesh-xr-toolkit),
built from the toolkit's starter template. It walks the wearer through a routine service of a bench vice, one step
at a time. On an Android XR headset it shows the 3D model of the vice beside the panel, within arm's reach.

The wearer can grab the vice to move it, and scale it with two hands. **Confirm**, **Next** and **Back** are defined
once and run from a dock, from a palm-up hand menu and by voice.
Confirm marks the shown step done and moves on. Each command is disabled when it cannot run. Debug builds have
simulated hands with an adb receiver. The tests run those hands on a virtual clock, and Robolectric screenshot tests
draw the screen.

## Build and run

Requirements: JDK 17 or newer and the Android SDK platform 37.1 (Android Studio, or `ANDROID_HOME` /
`local.properties` pointing at the SDK).

```bash
./gradlew assembleDebug testDebugUnitTest   # the app and the tests; the screenshot lands in app/build/screenshots/
./gradlew installDebug                      # on an Android XR emulator or device, or a phone
```

The toolkit version is `xrToolkitVersion` in [gradle.properties](gradle.properties), used for every
`com.datamesh.xr` module.

## What is where

| File | What it does |
|---|---|
| `app/src/main/.../AppCommands.kt` | The commands (Confirm, Next, Back), defined once as `XrCommand`s on the procedure: the dock, the hand menu and voice all use this list |
| `app/src/main/.../MaintenanceProcedure.kt` | The steps (from `strings.xml`) and where the wearer is: the step shown and the steps confirmed |
| `app/src/main/.../MaintenanceApp.kt` | Voice (`VoiceCommands` on the platform recognizer), the hand menu (`HandMenuEngine`), the 3D model and the screen |
| `app/src/main/.../MainScreen.kt` | The step card, the `CommandDock` and the `HandMenu`; stateless, so tests can draw it |
| `app/src/main/.../XrDevice.kt` | On Android XR: the Jetpack XR session, Full Space, device tracking, the device's hands (`ArCoreHandSource`) and the main panel as drawn (`RenderedPanelProbe`) |
| `app/src/main/.../ViewEstimate.kt` | Where the eye probably is, from the drawn main panel; whether a device head pose can be trusted (the emulator's cannot) |
| `app/src/main/.../AssemblyModel.kt` | Loads `assets/models/bench_vice.glb` into a SceneCore `GltfModelEntity`, places it once about 0.6 m from the eye, and applies the grabs |
| `app/src/main/.../ViceManipulation.kt` | Grab, move and two-hand scale of the vice (`ObjectManipulator`): upright, 0.5 to 3 times its size |
| `app/src/main/.../WorldHandMenu.kt` | On Android XR: the hand menu in a SceneCore panel at the engine's `menu.pose` |
| `app/src/main/.../FingertipMarkers.kt` | Small dots at the simulated hands' fingertips; green while a hand pinches |
| `app/src/main/.../StarterTheme.kt` | The theme preset |
| `app/src/debug/.../AppHands.kt` | Debug builds: the device's hands, or simulated hands with `--ez sim true`; the adb receiver and the `vice_aim` and `poke_button` commands |
| `app/src/release/.../AppHands.kt` | Release builds: the device's hands, or `NoHandSource` without them (dock and voice only) |
| `app/src/testDebug/.../ConfirmButtonTest.kt` | Simulated hands raise the palm and poke the hand menu's Confirm button; the app's commands and procedure take the click |
| `app/src/testDebug/.../ViceScaleTest.kt` | Simulated hands grab the vice with both hands and spread them: it scales, stays upright and stops at its limits |
| `app/src/testDebug/.../InViewTest.kt` | Hands posed from the panel estimate: the hand menu, the vice and the fingertips land in view, in front of the panel |
| `app/src/testDebug/...` | Also: screenshots, the adb commands, voice, record and replay, the procedure, the model's asset and placement, and a test that starts the app and raises the hand menu over its receiver |

## Simulated hands over adb (debug builds)

A debug build uses the device's hands, like a release build. To use simulated hands instead (the Android XR
emulator gives no hand joints), launch it with `--ez sim true`. Without a session (a phone, Robolectric) it always
uses simulated hands. With the device's hands in use, the receiver logs each command as ignored.

On Android XR the simulated hands are posed from an eye estimated from the main panel, which is in view at launch:
the emulator's own head pose is fixed and is not where its camera is. The hands, the hand menu at the palm and the
vice then appear in front of the panel, and small dots mark the fingertips (green while a hand pinches). Move the
emulator's camera back to the start if they drift out of view.

```bash
A=com.example.maintenance
adb shell am start -S -n $A/.MainActivity --ez sim true
S="adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd"
adb logcat -s XrStarterSim MaintenanceXr                                     # each command: done, failed or ignored
```

The hand menu:

```bash
$S "palm_up:left"              # the hand menu appears beside the left palm
$S "pointer:right"
$S "poke_button:right:0"       # presses Confirm
$S "poke_button:right:1"       # presses Next
$S "hide:all"
```

Grab and move the vice with one hand. A simulated pinch grabs along the hand's ray, so these are far grabs:

```bash
$S "vice_aim:right"            # the right hand's ray on the vice
$S "pinch:right"               # grabbed: the right fingertip dots turn green
$S "nudge:right:0.1,0,0"       # moves it right (offsets in metres, head frame: x right, y up, -z ahead)
$S "nudge:right:0,0.05,0"      # and up
$S "release:right"
```

Scale it with two hands: hold it with both, then spread them (or bring them together to shrink it):

```bash
$S "vice_aim:left"
$S "vice_aim:right"
$S "pinch:left"
$S "pinch:right"               # held with both hands
$S "nudge:left:-0.06,0,0"
$S "nudge:right:0.06,0,0"      # spread: the vice grows, up to 3 times its size
$S "release:left"
$S "release:right"             # it keeps the new size
```

Leave a moment between commands (each one animates for about a quarter of a second). The toolkit's grammar
(`palm_up`, `pointer`, `point`, `poke`, `nudge`, `aim`, `pinch`, `release`, `hide`) is in its
[sim docs](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/sim.md#text-commands-adb).

## Next steps

- On a headset, check the device path, which no test here covers: the permission prompts, the vice's placement,
  the hand menu panel at the palm, grabbing the vice near and with the system's cursor, two-hand scale on real
  hands, and the `PalmUpConfig`, `PokeConfig` and smoothing defaults (`adb logcat -s MaintenanceXr XrToolkitHands`).
- Step-by-step tutorials built on this template, each ending with a test:
  [tutorials](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/README.md). Comment lines
  `tutorial:<id> begin` / `end` mark the code they quote; they do nothing in your app.
- AI coding assistants: see [AGENTS.md](AGENTS.md).
