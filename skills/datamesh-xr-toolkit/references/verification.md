# Verifying without a headset

Work through the steps in order and stop at the first one that can show the change. Only thresholds, system gestures
and comfort need real hands.

## 1. Unit tests with simulated or recorded hands

`SimulatedHandSource` takes a clock, so a test steps time itself and never sleeps. Call `tick()` after moving the
clock to produce the next frame, then feed `frames.value` to the code under test. A complete example is
`HandMenuEngineTest` in the toolkit's `toolkit-commands` tests.

```kotlin
var now = 0L
val sim = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })
sim.palmUp(HandSide.LEFT)
repeat(30) { now += 33; sim.tick(); state = engine.update(sim.frames.value, count, { true }, metresPerDp) }
assertTrue(state.shown)
```

Recordings are JSON lines: replay one with `RecordedHandSource(recording, clock = { now })` and `tick()`, or walk
`HandRecording.frames` directly. Make a recording in a test by feeding `HandRecorder.add` from a simulated source.
See [recording: in unit tests](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/recording.md#in-unit-tests).

## 2. Robolectric screenshots

Render the composable on the JVM and write a PNG, then open the image and look at it. The pattern (from the sample's
tests and the starter template's `MainScreenShotTest`):

```kotlin
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-hdpi")
class MyShotTest {
    @Test fun dock() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { XrThemeProvider(XrThemes.Additive) { CommandDock(commands, CommandBar.CardWidth.dp) } }
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.findViewById<View>(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("build/screenshots/dock.png").apply { parentFile.mkdirs() }.outputStream()
            .use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
```

The module needs `testOptions.unitTests.isIncludeAndroidResources = true` and `testImplementation` of JUnit and
Robolectric. Anything driven by simulated hands in a composition should tick on `Dispatchers.Main`, so the shots use
Robolectric's virtual time and come out the same on every run.

## 3. The emulator, with adb

The Android XR emulator has no palm-up, poke or pinch hand input; the debug build's simulated hands stand in. The
app's debug source set registers a broadcast receiver that runs `SimCommand.parse(text)?.apply(hands)` (the starter
template already has one; its action is `<applicationId>.SIM_HAND`).

```bash
./gradlew installDebug
A=your.application.id
adb shell am start -S -n $A/.MainActivity
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "palm_up:left"        # raise the hand menu
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "pointer:right"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "poke_button:right:0"  # needs the app to resolve the button
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "aim:right:0.25,1.5,-1.5"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "pinch:right"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "release:right"
adb shell am broadcast -p $A -a $A.SIM_HAND --es cmd "hide:all"
adb exec-out screencap -p > shot.png
```

The full grammar (sides, units, `poke`, `point`, `nudge`) is in
[sim: text commands](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/sim.md#text-commands-adb).
With `SimRecordings`, the same receiver also takes `record_start:<file>`, `record_stop`, `replay:<file>[:loop]` and
`replay_stop`
([recording on the emulator](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/recording.md#on-the-emulator-adb)).
On a keyboard, forward key-down events to `SimKeyboard.handle(keyCode, hands)` (H palm, J point, F aim, P pinch).

### Device mode on the emulator

The toolkit's sample has a Device mode that runs on the device's hands, head pose, planes and anchors. On the
Android XR emulator it exercises placement on the emulator's simulated room: with no hand seen, Placement aims with
gaze and places with its **Confirm** button. If hand tracking is refused or unsupported, the sample switches back to
Simulated mode.

```bash
./gradlew :sample:installDebug
adb shell am start -S -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 4   # 4 placement, 9 solvers
adb logcat -s XrToolkitHands XrToolkitAnchors
```

Device mode is the default where the Android XR spatial API exists; entering it asks for the hand-tracking,
head-tracking and scene-understanding permissions. `--es mode simulated` starts in Simulated mode instead. See
[README: Testing on a device](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/README.md#testing-on-a-device)
for what each screen shows.

## 4. A device

Use the sample's Device mode (or your app with `ArCoreHandSource`) and compare the live values it logs with the
config defaults; then set the matching config class in your app. Write down which device a tuned value was checked
on.
