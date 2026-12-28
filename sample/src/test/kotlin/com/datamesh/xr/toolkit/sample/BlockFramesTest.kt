// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.datamesh.xr.toolkit.ui.xrScrim
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.PanelFrame
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrCheckbox
import com.datamesh.xr.toolkit.ui.XrDialog
import com.datamesh.xr.toolkit.ui.XrProgress
import com.datamesh.xr.toolkit.ui.XrSlider
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.XrToggleButton
import com.datamesh.xr.toolkit.ui.diagnostics.FrameTimes
import com.datamesh.xr.toolkit.ui.diagnostics.MemoryStats
import com.datamesh.xr.toolkit.ui.diagnostics.ThermalLevel
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnostics
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnosticsPanel
import java.io.File
import java.time.Duration
import kotlin.math.sin
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/**
 * Records the frame sequences behind the README's UX building-block previews (`docs/images/blocks/`): each test plays
 * one demo, or a small scripted scene, on the main looper's virtual clock (the same clock the simulated hands and the
 * demos' auto-play loops run on) and writes a PNG every 66 ms of output (15 fps) to `<dir>/<clip>/f0000.png ...`.
 * `scripts/record-blocks.sh` runs this class and turns the frames into the previews.
 *
 * Skipped unless `-Pblocks=<dir>` is given, so the normal unit-test run neither records nor slows down.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class BlockFramesTest {
    @get:Rule val activities = ShotActivities()
    private val out: String? = System.getProperty("blocks.dir")?.takeIf { it.isNotBlank() }

    @Before fun onlyWhenAsked() = assumeTrue("-Pblocks=<dir> records the README previews", out != null)

    // Demos that play a loop on their own.
    @Test fun farPinch() = record("far-pinch", 0, 7_800, speed = 2.0) { Demo { FarPinchDemo() } }
    @Test fun nearMenu() = record("near-menu", 1_000, 8_500, speed = 1.5) { Demo { PlacementDemo() } }
    @Test fun tapToPlace() = record("tap-to-place", 9_300, 16_200, speed = 1.5) { Demo { PlacementDemo() } }
    @Test fun manipulation() = record("object-manipulation", 800, 16_400, speed = 3.0) { Demo { ManipulationDemo() } }
    @Test fun grab() = record("manipulation-grab", 800, 4_000) { Demo { ManipulationDemo() } }
    @Test fun boundsControl() = record("bounds-control", 3_900, 12_500, speed = 2.0) { Demo { ManipulationDemo() } }
    @Test fun twoHandScale() = record("two-hand-scale", 12_300, 16_500) { Demo { ManipulationDemo() } }
    @Test fun constraints() = record("manipulation-constraints", 800, 4_000) {
        Demo { ManipulationDemo(constraintToggles = true, constraints = setOf(SampleConstraint.SLIDE_FLAT, SampleConstraint.UPRIGHT)) }
    }
    @Test fun lists() = record("lists-flick", 0, 9_000, speed = 2.0) { Demo { ListsDemo() } }
    @Test fun focusList() = record("focus-list", 0, 13_000, speed = 2.5, w = 600, h = 640) { Demo(600, 640) { FocusListDemo() } }
    @Test fun handCoach() = record("hand-coach", 0, 3_000) { Demo { FeedbackDemo() } }
    @Test fun sayIt() = record("say-it-heard", 3_000, 9_000, speed = 1.5) { Demo { FeedbackDemo() } }
    @Test fun dwell() = record("dwell-ring", 0, 3_000) { Demo { SolversDemo() } }
    @Test fun arrow() = record("directional-arrow", 7_000, 11_500, speed = 1.5) { Demo { SolversDemo() } }
    @Test fun surface() = record("surface-magnetism", 1_500, 7_000, speed = 1.5) { Demo { SolversDemo() } }
    @Test fun stick() = record("pinch-drag-stick", 0, 4_000) { Demo { StickDemo() } }
    @Test fun hold() = record("hold-to-confirm", 4_000, 8_000) { Demo { StickDemo() } }
    @Test fun replay() = record("recording-replay", 0, 3_600) { Demo { ReplayDemo() } }

    // Small scripted scenes for components the demos show only as static states or behind buttons.
    @Test fun pressableButton() = record("pressable-button", 0, 3_600, w = 560, h = 300) { PressScene() }
    @Test fun handMenu() = record("hand-menu", 0, 5_000, w = 560, h = 560) { HandMenuScene() }
    @Test fun controls() = record("controls", 0, 5_000, w = 480, h = 520) { ControlsScene() }
    @Test fun dialog() = record("dialog", 0, 3_200, w = 560, h = 360) { DialogScene() }
    @Test fun diagnostics() = record("diagnostics", 0, 4_000, w = 420, h = 300) { DiagnosticsScene() }

    /** The five theme presets side by side: one still frame. */
    @Config(qualifiers = "w1100dp-h440dp-hdpi")
    @Test fun themes() = record("themes", 0, 0, w = 1100, h = 440) { ThemesScene() }

    @Composable private fun Demo(w: Int = 720, h: Int = 1000, content: @Composable () -> Unit) =
        Box(Modifier.size(w.dp, h.dp).background(Color.Black)) { content() }

    /**
     * Plays [content] and writes frames from [fromMs] to [toMs] (virtual ms since it was composed), one every 66 ms of
     * output; [speed] above 1 skips time between frames (a time lapse). [toMs] equal to [fromMs] writes one frame.
     */
    private fun record(name: String, fromMs: Long, toMs: Long, speed: Double = 1.0, w: Int = 720, h: Int = 1000,
                       content: @Composable () -> Unit) {
        val dir = File(out!!, name).apply { mkdirs() }
        // With the choreographer paused, frames (and so the demos' frame clocks) run only as the clock is advanced, as in
        // StickShotTest; ShotActivities unpauses it after the test.
        ShadowChoreographer.setPaused(true)
        val activity = activities.launch()
        activity.setContent { content() }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        val root: View = activity.findViewById(android.R.id.content)
        // The short sleep keeps real-time work (Compose's other threads) from falling behind, as in FarPinchShotTest.
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(10); looper.idleFor(Duration.ofMillis(TickMs)); t += TickMs } }
        val ticksPerFrame = (FrameMs * speed / TickMs).toLong().coerceAtLeast(1)
        runTo(maxOf(fromMs, TickMs)) // at least one frame: with the choreographer paused, nothing is laid out before it
        var n = 0
        while (true) {
            shoot(root, w, h, File(dir, "f%04d.png".format(n++)))
            if (t >= toMs) break
            runTo(t + ticksPerFrame * TickMs)
        }
    }

    /** Draws [root] and keeps its top-left [w] x [h] dp, the scene's size (the window beyond it is not part of it). */
    private fun shoot(root: View, w: Int, h: Int, file: File) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val d = root.resources.displayMetrics.density
        val crop = Bitmap.createBitmap(bmp, 0, 0, minOf(bmp.width, (w * d).toInt()), minOf(bmp.height, (h * d).toInt()))
        file.outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val TickMs = 33L
        const val FrameMs = 66.0
    }
}

/** The virtual time since this composable started, updated every tick. */
@Composable
private fun clockMs(): Long {
    val start = remember { SystemClock.uptimeMillis() }
    var now by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(16); now = SystemClock.uptimeMillis() - start } }
    return now
}

/** One poke of a fingertip through the real poke state machine, [t] 0..1 of the poke; null when the poke is outside. */
private class Poke {
    private val machine = PokeStateMachine()
    private val mapping = PanelMapping(0f, 0f, metresPerDp = 0.001f)
    private val buttons = mapping.buttons(listOf(com.datamesh.xr.toolkit.math.RectDp(0f, 0f, 100f, 100f)))
    var clicks = 0
        private set

    /** The visual at [ms] into a poke lasting [lengthMs]; idle outside it. */
    fun visual(ms: Long, lengthMs: Long): PressVisual {
        if (ms < 0 || ms > lengthMs) return PressVisual.IDLE
        val c = mapping.toLocal(50f, 50f)
        val r = machine.update(Vec3(c.x, c.y, pokeDepthAt(ms.toFloat() / lengthMs)), buttons, ms)
        if (r.clicked != null) clicks++
        return r.visuals[0]
    }
}

@Composable
private fun Stage(width: Int, height: Int, theme: XrTheme = XrThemes.Additive, content: @Composable () -> Unit) =
    XrThemeProvider(theme) {
        Box(Modifier.size(width.dp, height.dp).background(Color.Black), contentAlignment = Alignment.Center) { content() }
    }

/** Three buttons; the fingertip pokes the first, then the second: proximity glow, press depth, release. */
@Composable
private fun PressScene() {
    val t = clockMs()
    val pokes = remember { listOf(Poke(), Poke()) }
    val visuals = listOf(pokes[0].visual(t - 200, 1_500), pokes[1].visual(t - 1_900, 1_500), PressVisual.IDLE)
    Stage(560, 300, XrThemes.Mrtk3Style) {
        Row(Modifier.graphicsLayer { scaleX = 1.7f; scaleY = 1.7f }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PressableButton(cmd("Confirm", Icons.Rounded.Check, CommandStyle.FILLED), visuals[0])
            PressableButton(cmd("Edit", Icons.Rounded.Edit, CommandStyle.TONAL), visuals[1])
            PressableButton(cmd("Back", Icons.Rounded.Close, CommandStyle.TEXT), visuals[2])
        }
    }
}

/** The hand menu's real scale, as in [HandMenuDemo]. */
private const val MenuMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * The left palm turns up and the menu appears beside it, the right index finger pokes a button, then the palm turns
 * away and the menu hides: the simulated hand through the real [HandMenuEngine], drawn by the hand-menu demo's view.
 */
@Composable
private fun HandMenuScene() {
    var clicked by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { clicked = it })
    val source = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
    val engine = remember { HandMenuEngine() }
    var frame by remember { mutableStateOf(HandsFrame.EMPTY) }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    LaunchedEffect(source) {
        startSimHands(source)
        source.palmAway(HandSide.LEFT)
        source.frames.collect { f ->
            frame = f
            val state = engine.update(f, commands.size, { commands[it].enabled }, MenuMetresPerDp)
            menu = state
            state.clicked?.let { commands.getOrNull(it)?.onClick?.invoke() }
        }
    }
    LaunchedEffect(source) {
        val d = kotlinx.coroutines.Dispatchers.Main
        kotlinx.coroutines.withContext(d) {
            kotlinx.coroutines.delay(300); source.palmUp(HandSide.LEFT)
            kotlinx.coroutines.delay(900); source.pointer(HandSide.RIGHT)
            kotlinx.coroutines.delay(700)
            menu.pose?.let { pose ->
                val r = HandMenuLayout.buttons(commands.size)[1]
                val centre = PanelFrame.toWorld(r.centerX, r.centerY, pose, menu.widthDp, menu.heightDp, MenuMetresPerDp)
                source.press(HandSide.RIGHT, centre, pose.rotation.rotate(Vec3(0f, 0f, 1f)))
            }
            kotlinx.coroutines.delay(1_300); source.hide(HandSide.RIGHT)
            kotlinx.coroutines.delay(300); source.palmAway(HandSide.LEFT)
        }
    }
    Box(Modifier.size(560.dp, 560.dp).background(Color.Black)) {
        Viewport(frame, menu, commands.size, Modifier.size(560.dp, 520.dp)) {
            XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(commands, menu.visuals) }
        }
        Text(clicked?.let { "Ran: $it" } ?: " ", Modifier.align(Alignment.BottomCenter).padding(8.dp),
            style = XrType.Body, color = XrThemes.Additive.colors.textHi)
    }
}

/** A toggle poked, then a checkbox, a switch and a slider changing, and a progress bar following the slider. */
@Composable
private fun ControlsScene() {
    val t = clockMs()
    val poke = remember { Poke() }
    val visual = poke.visual(t - 200, 1_200)
    val on = t in 900L..4_400L
    val value = when {
        t < 2_200 -> 3f
        t < 3_200 -> 3f + 5f * (t - 2_200) / 1_000f
        t < 4_400 -> 8f
        else -> 8f - 5f * ((t - 4_400) / 500f).coerceAtMost(1f)
    }
    Stage(480, 520) {
        Column(Modifier.width(380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            XrToggleButton("Alerts", on, {}, icon = Icons.Rounded.Notifications, visual = visual)
            XrCheckbox("Captions", t in 1_400L..4_600L, {})
            XrSwitch("Auto save", t in 1_800L..4_800L, {}, Modifier.fillMaxWidth())
            XrSlider("Volume", value, {}, Modifier.fillMaxWidth(), valueRange = 0f..10f, steps = 9, valueText = value.toInt().toString())
            XrProgress(value / 10f, "Download", Modifier.fillMaxWidth(), "${(value * 10).toInt()}%")
        }
    }
}

/** A dialog whose primary action is poked. */
@Composable
private fun DialogScene() {
    val t = clockMs()
    val poke = remember { Poke() }
    val visual = poke.visual(t - 600, 1_600)
    Stage(560, 360) {
        XrDialog("Save changes?", "Your edits to this layout have not been saved yet.",
            listOf(cmd("Save", Icons.Rounded.Check, CommandStyle.FILLED), cmd("Discard", Icons.Rounded.Close, CommandStyle.TEXT)),
            visuals = listOf(visual, PressVisual.IDLE))
    }
}

/** The diagnostics panel with live-looking values: frame rate dipping as the device warms, then collapsed. */
@Composable
private fun DiagnosticsScene() {
    val t = clockMs()
    val mb = 1024L * 1024L
    val warm = (t / 4_000f).coerceIn(0f, 1f)
    val fps = 89f - 18f * warm + 1.5f * sin(t / 180f)
    val d = XrDiagnostics(
        FrameTimes(fps = fps, meanFrameMs = 1_000f / fps, p95FrameMs = 1_000f / fps + 3f + 2f * warm, maxFrameMs = 30f, frames = 120),
        MemoryStats(javaHeapUsedBytes = (38 + (t / 400)) * mb, javaHeapMaxBytes = 512 * mb, nativeHeapBytes = 61 * mb),
        when { t < 1_500 -> ThermalLevel.NONE; t < 2_800 -> ThermalLevel.LIGHT; else -> ThermalLevel.MODERATE },
    )
    val labels = sampleDiagnosticsLabels()
    Stage(420, 300) {
        XrDiagnosticsPanel(d, labels, expanded = true, onExpandedChange = {}, Modifier.graphicsLayer { scaleX = 1.4f; scaleY = 1.4f })
    }
}

/** The five presets, each on the backdrop it is made for. */
@Composable
private fun ThemesScene() {
    Row(Modifier.size(1100.dp, 440.dp).background(Color.Black).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        XrThemes.all.forEach { theme ->
            val bg = when (theme) { XrThemes.Passthrough -> Modifier.roomBackdrop(); XrThemes.Mrtk3Style -> Modifier.background(Color(0xFF808080)); else -> Modifier.background(Color.Black) }
            XrThemeProvider(theme) {
                Column(Modifier.width(208.dp).then(bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(theme.name, Modifier.xrScrim(theme.colors), style = XrType.Title, color = theme.colors.textHi)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PressableButton(cmd("Confirm", Icons.Rounded.Check, CommandStyle.FILLED), PressVisual.IDLE)
                        PressableButton(cmd("Edit", Icons.Rounded.Edit, CommandStyle.TONAL), PressVisual(com.datamesh.xr.toolkit.input.PressPhase.NEAR, 0.8f))
                    }
                    XrToggleButton("Alerts", true, {}, icon = Icons.Rounded.Notifications)
                    XrSwitch("Auto save", true, {}, Modifier.fillMaxWidth())
                    XrSlider("Volume", 6f, {}, Modifier.fillMaxWidth(), valueRange = 0f..10f, steps = 9, valueText = "6")
                }
            }
        }
    }
}
