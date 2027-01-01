# XR Starter

A new native Android XR app with [DataMesh XR Toolkit](https://github.com/DataMeshAI/datamesh-xr-toolkit) already
wired in: a theme, commands defined once and shown in a dock, a palm-up hand menu and voice, simulated hands with an
adb receiver in debug builds, and a Robolectric screenshot test.

## Start a project

Copy this directory, then rename the package and the app. Use the tag of the latest toolkit release, so the
template matches the toolkit version it pins:

```bash
git clone --depth 1 --branch <release tag> https://github.com/DataMeshAI/datamesh-xr-toolkit.git
cp -R datamesh-xr-toolkit/templates/starter my-app
cd my-app
./scripts/new-app.sh com.acme.inspect "Site Inspect"   # package and application ID, app name
git init
```

Or, with Node.js, copy only this directory with [degit](https://github.com/Rich-Harris/degit):

```bash
npx degit DataMeshAI/datamesh-xr-toolkit/templates/starter#<release tag> my-app
cd my-app && ./scripts/new-app.sh com.acme.inspect "Site Inspect"
```

`new-app.sh` replaces the placeholder package, app name and Gradle project name in the project's text files and
moves the package directories. It deletes nothing; the emptied placeholder directories stay behind.

## Build and run

Requirements: JDK 17 or newer and the Android SDK platform 37.1 (Android Studio, or `ANDROID_HOME` /
`local.properties` pointing at the SDK).

```bash
./gradlew assembleDebug testDebugUnitTest   # the app and the tests; the screenshot lands in app/build/screenshots/
./gradlew installDebug                      # on an Android XR emulator or device, or a phone
```

The toolkit version is `xrToolkitVersion` in [gradle.properties](gradle.properties), used for every
`com.datamesh.xr` module.

On `main`, the template's Listen switch uses `ContinuousListening`, which is newer than toolkit 0.14.0: until the
next release, a copy taken from `main` builds only against the toolkit built from the same commit
(`./gradlew publishToMavenLocal` in the toolkit, then `-PxrToolkitVersion=<its version> -PuseMavenLocal=true` here).
A copy taken from a release tag builds against that release.

## What is where

| File | What it does |
|---|---|
| `app/src/main/.../AppCommands.kt` | The commands, defined once as `XrCommand`s: the dock, the hand menu and voice all use this list |
| `app/src/main/.../StarterApp.kt` | Voice (`VoiceCommands` on the platform recognizer) and the hand menu (`HandMenuEngine`) |
| `app/src/main/.../AppListen.kt` | The Listen switch: the wearer's choice, kept across launches and off at first; `ContinuousListening` starts the one-shot recognizer again after each utterance while the app is in front |
| `app/src/main/.../MainScreen.kt` | The card, the `CommandDock` and the `HandMenu`; stateless, so tests can draw it |
| `app/src/main/.../StarterTheme.kt` | The theme preset |
| `app/src/debug/.../AppHands.kt` | Debug builds: `SimulatedHandSource` and the adb receiver |
| `app/src/release/.../AppHands.kt` | Release builds: no hand tracking yet (`NoHandSource`); replace with `ArCoreHandSource` |
| `app/src/testDebug/...` | A screenshot test, a test of the adb commands (simulated hands on a virtual clock), a voice test, a Listen switch test (`ListenTest`), a record-and-replay test, and a test that starts the app and raises the hand menu over its receiver |

## Simulated hands over adb (debug builds)

```bash
A=com.example.xrstarter
adb shell am start -S -n $A/.MainActivity
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "palm_up:left"         # the hand menu appears
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "pointer:right"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "poke_button:right:1"   # presses Next
adb logcat -s XrStarterSim                                                   # each command: done or failed
```

The command grammar is in the toolkit's
[sim docs](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/sim.md#text-commands-adb).

## Next steps

- On a headset, draw the hand menu in a spatial panel at the engine's `menu.pose`, and use the device's hands
  (`ArCoreHandSource`, after a Jetpack XR session and the hand-tracking permission). The toolkit's
  [sample app](https://github.com/DataMeshAI/datamesh-xr-toolkit/tree/main/sample) shows both.
- Step-by-step tutorials built on this template, each ending with a test:
  [tutorials](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/tutorials/README.md). Comment lines
  `tutorial:<id> begin` / `end` mark the code they quote; they do nothing in your app.
- AI coding assistants: see [AGENTS.md](AGENTS.md).
