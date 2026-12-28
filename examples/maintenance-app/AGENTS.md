# AGENTS.md

Instructions for AI coding assistants working on this app. It is a native Android XR app (Kotlin, Jetpack Compose,
Jetpack XR) built on DataMesh XR Toolkit.

- Read the toolkit's skill first:
  [SKILL.md](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/skills/datamesh-xr-toolkit/SKILL.md).
  It says when to use the toolkit, the rules every screen follows and how to verify a change without a headset.
- Build and test: `./gradlew assembleDebug testDebugUnitTest`. After a UI change, open
  `app/build/screenshots/*.png` and look at it.
- Commands are defined once, in `AppCommands.kt`. Add a command there, not as a separate button or voice phrase.
- Simulated hands are debug-only (`app/src/debug`); keep `toolkit-sim` out of `app/src/main` and release builds.
- Check hand input on the emulator with the adb commands in
  [README.md](README.md#simulated-hands-over-adb-debug-builds), or in a unit test with `SimHands` (a virtual clock),
  before asking anyone to try it on a device.
- The toolkit version is `xrToolkitVersion` in `gradle.properties`.
