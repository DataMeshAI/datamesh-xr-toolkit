# Verifying without a headset

Work through the steps in order and stop at the first one that can show the change. Only thresholds, system gestures
and comfort need real hands.

## 1. Unit tests with simulated or recorded hands

`SimulatedHandSource` takes a clock, so a test steps time itself and never sleeps. Call `tick()` after moving the
clock to produce the next frame, then feed `frames.value` to the code under test. This plain JUnit test raises the
left palm, brings the right hand up, pokes the second button of the hand menu and checks the click; it is the
starter template's [`SimHands.kt`](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/SimHands.kt) and [`SimCommandTest.kt`](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/SimCommandTest.kt) in one file (the starter's `runSimCommand` does the same
from an adb `poke_button` command).

```kotlin
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.PanelFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandMenuPokeTest {
    private val metresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale
    private val count = 3
    private var now = 0L
    private val sim = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })
    private val engine = HandMenuEngine()
    private var state = HandMenuEngine.HandMenuState()
    private val clicks = mutableListOf<Int>()

    /** Advances the virtual clock by [ms] in 33 ms frames, feeding each frame to the engine. */
    private fun step(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 33
            sim.tick()
            state = engine.update(sim.frames.value, count, { true }, metresPerDp)
            state.clicked?.let { clicks += it }
        }
    }

    @Test fun pokeTheSecondButton() {
        sim.palmUp(HandSide.LEFT)
        step(1_000)
        assertTrue(state.shown)
        sim.pointer(HandSide.RIGHT)
        step(500)
        // The button's centre in the world, from the menu's pose and layout; the press goes along the panel normal.
        val pose = state.pose!!
        val button = HandMenuLayout.buttons(count)[1]
        val centre = PanelFrame.toWorld(button.centerX, button.centerY, pose, state.widthDp, state.heightDp, metresPerDp)
        val normal = pose.rotation.rotate(Vec3(0f, 0f, 1f))
        sim.press(HandSide.RIGHT, centre, normal)
        step(1_500)
        assertEquals(listOf(1), clicks)
    }
}
```

Recordings are JSON lines: replay one with `RecordedHandSource(recording, clock = { now })` and `tick()`, or walk
`HandRecording.frames` directly. Make a recording in a test by feeding `HandRecorder.add` from a simulated source.
See [recording: in unit tests](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/recording.md#in-unit-tests).

### A view seen from the eye

When the scene has equipment or targets, check on the JVM that no card covers them. Place each view with
`XrUiPlacement.place(doc, limits, head, entityPose, config, kits, actions)` on the target device's layout limits,
from two heads: level and looking down at the entity. Take the equipment's corners as angles from `placement.head`
and assert that no card's box (`leftDeg`, `rightDeg`, `topDeg`, `bottomDeg`) overlaps them (for a `below` row: every
card's top below the equipment's lowest corner), and that the view has an anchor.
Do the same for menus and HUDs you place yourself. The pump-alarm example's
[PumpLayoutTest](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/examples/pump-alarm/app/src/test/kotlin/com/example/pumpalarm/PumpLayoutTest.kt)
does this for every view; the [Godot game example](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/docs/godot-game.md#running-and-testing)
checks its HUD, bag and menu against the rings headless. The overlay is still approximate: this checks the layout,
not how well it lines up with the real equipment.

## 2. Robolectric screenshots

Render the composable on the JVM and write a PNG, then open the image and look at it. The pattern (from the sample's
tests and the starter template's [`MainScreenShotTest`](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/templates/starter/app/src/testDebug/kotlin/com/example/xrstarter/MainScreenShotTest.kt)):

```kotlin
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.CommandDock
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-hdpi")
class MyShotTest {
    private val commands = listOf(XrCommand("Confirm", Icons.Rounded.Check, CommandStyle.FILLED) {})

    @Test fun dock() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { XrThemeProvider(XrThemes.Additive) { CommandDock(commands, CommandBar.CardWidth.dp) } }
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.findViewById<View>(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("build/screenshots/dock.png").apply { parentFile?.mkdirs() }.outputStream()
            .use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
```

The hand menu shows only after the palm has been up for a moment, so a hand-menu shot raises the palm first and
advances Robolectric's clock. Give the simulator that clock (`SystemClock.uptimeMillis()` is Robolectric's virtual
time in a test), so the dwell elapses as the looper idles:

```kotlin
val sim = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { SystemClock.uptimeMillis() })
sim.palmUp(HandSide.LEFT)
val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
activity.setContent { MainScreen(sim) }   // your screen with the dock and the hand menu
shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_500))
// then draw android.R.id.content to a Bitmap and write it, as above
```

Gradle runs unit tests in the module directory, so `build/screenshots/` is `app/build/screenshots/` in the project.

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

The emulator's head pose is fixed and is not where its camera is. Any workaround for that (an eye estimated in front
of the main panel) belongs behind an explicit emulator or simulated switch in your app; on a device, place from
`HandsFrame.head` (SKILL.md "On a real device").

Device mode is the default where the Android XR spatial API exists; entering it asks for the hand-tracking,
head-tracking and scene-understanding permissions. `--es mode simulated` starts in Simulated mode instead. See
[README: Testing on a device](https://github.com/DataMeshAI/datamesh-xr-toolkit/blob/main/README.md#testing-on-a-device)
for what each screen shows.

## 4. A device

Use the sample's Device mode (or your app with `ArCoreHandSource`) and compare the live values it logs with the
config defaults; then set the matching config class in your app. Write down which device a tuned value was checked
on.
