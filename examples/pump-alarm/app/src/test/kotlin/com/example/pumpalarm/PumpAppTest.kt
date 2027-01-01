// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.datamesh.xr.toolkit.voice.PushToTalkStatus
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The whole app off Android XR (no session: the cards alone), on the JVM. Each view passes the pre-display check for
 * industrial glasses on the Aura profile and is drawn with the synthetic data; the buttons move between the views.
 * Writes `pump-alarm*.png` to build/screenshots (or -Pscreenshots=<dir>): open them after changing the UI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h900dp-hdpi")
class PumpAppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun showApp() {
        rule.setContent {
            // A dark backdrop for viewing the image only: on the glasses black is transparent.
            Box(Modifier.background(Color.Black)) { PumpAlarmApp(clock = { 10L * 60_000L }, updateMs = null) }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Pump B temperature high", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theOverviewIsShownWithTheSyntheticData() {
        showApp()
        // The placeholder is filled from the data: pump B at ten minutes.
        val celsius = FakeDataSource(10L * 60_000L).sample(10L * 60_000L).getValue(Pump.B.temp).text
        rule.onNodeWithText("Pump B temperature high: $celsius °C").assertExists()
        rule.onNodeWithText("Details").assertExists()
        rule.onNodeWithText("Device: not Android XR").assertExists()
        shoot("pump-alarm.png")
    }

    @Test fun theButtonsMoveBetweenTheViews() {
        showApp()
        go("Details", "Outlet temperature")
        shoot("pump-alarm-details.png")
        go("Sensor location", "Temp sensor")
        rule.onNodeWithText("Shown on the pump; indicative").assertExists()
        shoot("pump-alarm-sensor.png")
        go("Back", "Details")
        go("Fill in record", "Add note")
        shoot("pump-alarm-record.png")
        go("Add note", "Save note")
        go("Save note", "Add note")
        go("Back", "Details")
    }

    @Test fun aTapDoesNotSubmitTheRecord() {
        showApp()
        go("Fill in record", "Submit")
        rule.onNodeWithText("Submit").performClick()   // held to confirm: a tap does nothing
        rule.waitForIdle()
        rule.onAllNodes(hasText("submitted", substring = true)).assertCountEquals(0)
    }

    @Test fun aHeldSubmitOfAnEmptyRecordIsRefused() {
        showApp()
        go("Fill in record", "Submit")
        // Held past HoldConfig.holdMs: it runs, and the app refuses the record, which has no confirmed field.
        rule.onNodeWithText("Submit").performTouchInput { down(center); advanceEventTime(900); up() }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Not submitted", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        // The audit says the hold was refused, not that a record went through.
        assertEquals(listOf("outcome=refused: empty record"), submitOutcomes())
        shoot("pump-alarm-record-refused.png")
    }

    @Test fun aSpokenRecordIsSubmittedWithAHold() {
        showApp()
        go("Fill in record", "Manual reading")
        // Speech as the debug build takes it (typed in with adb on the emulator), through the app's voice path.
        say("eight six point four")
        repeat(3) { say("Correct") }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("86.4", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Submit").performClick()   // a tap: nothing
        rule.waitForIdle()
        rule.onAllNodes(hasText("submitted", substring = true)).assertCountEquals(0)
        rule.onNodeWithText("Submit").performTouchInput { down(center); advanceEventTime(900); up() }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Record submitted: reading", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("outcome=submitted"), submitOutcomes())
        // Submitted: back on the overview, and the next record starts empty.
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Pump B temperature high", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shoot("pump-alarm-record-submitted.png")
        go("Fill in record", "Say the number you read")
        rule.onAllNodes(hasText("86.4 °C", substring = true)).assertCountEquals(0)
    }

    /**
     * The wearer sees why a hold did nothing: on the status strip (the panel beside the cards in Full Space) the
     * refusal is in the body text colour, whole, on at most two lines and within the strip's height.
     */
    @Test fun theStripShowsARefusalWholeInTheBodyColour() {
        val refusal = PumpActions.submitMessage(emptyMap())
        var body = Color.Unspecified
        rule.setContent {
            PumpTheme {
                body = com.datamesh.xr.toolkit.theme.LocalXrTheme.current.colors.text
                Box(Modifier.testTag("strip")) { StatusStrip("not Android XR", refusal, talking = PushToTalkStatus.IDLE, voiceAvailable = true, talk = TalkButton.None) }
            }
        }
        rule.waitForIdle()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithText(refusal).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(body, layout.layoutInput.style.color)
        assertFalse("the refusal is cut off", layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue(layout.lineCount <= 2)
        val strip = rule.onNodeWithTag("strip").fetchSemanticsNode().size.height / rule.density.density
        assertTrue("strip is $strip dp", strip <= StripHeightDp)
    }

    /** The outcome of each `record.submit` line in the audit log (logcat, tag `PumpAlarm`). */
    private fun submitOutcomes(): List<String> = org.robolectric.shadows.ShadowLog.getLogsForTag(PumpDevice.LogTag)
        .map { it.msg }.filter { it.startsWith("audit: ") && " ${PumpActions.RecordSubmit} " in it }
        .map { it.substringAfter(" outcome=", "no outcome").let { o -> "outcome=$o" } }

    private fun say(text: String) {
        rule.activity.sendBroadcast(android.content.Intent("com.example.pumpalarm.SAY").putExtra("text", text).setPackage(rule.activity.packageName))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    @Test fun holdToTalkListensWhileHeldAndTalkBackTalksOnce() {
        // "Hold to talk" on the status strip: touch down presses, touch up releases, TalkBack's click listens for one
        // utterance; at least 48 dp high. The strip is drawn listening, for the screenshot.
        val events = mutableListOf<String>()
        val button = TalkButton(onPress = { events += "press" }, onRelease = { events += "release" }, onTap = { events += "tap" })
        rule.setContent {
            PumpTheme {
                Box(Modifier.background(Color.Black)) {
                    androidx.compose.foundation.layout.Column {
                        StatusStrip("xreal-aura", null, talking = PushToTalkStatus.IDLE, voiceAvailable = true, talk = button)
                        StatusStrip("xreal-aura", null, talking = PushToTalkStatus.LISTENING, voiceAvailable = true, talk = TalkButton.None)
                    }
                }
            }
        }
        rule.waitForIdle()
        val hold = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(HoldToTalkLabel))[0]
        hold.performTouchInput { down(center) }
        rule.waitForIdle()
        assertEquals(listOf("press"), events)
        hold.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf("press", "release"), events)
        hold.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf("press", "release", "tap"), events)
        val height = hold.fetchSemanticsNode().size.height / rule.density.density
        assertTrue("the button is $height dp high", height >= 48f)
        rule.onNodeWithText("Listening").assertExists()
        shoot("pump-alarm-strip.png")
    }

    @Test fun theKitDrawsTheTrendAndTheFields() {
        showApp()
        go("Details", "Outlet temperature")
        // The kit's trend, not its fallback.
        rule.onAllNodes(hasText("Rising for 30 min")).assertCountEquals(0)
        go("Back", "Details")
        go("Fill in record", "Manual reading")
        go("Add note", "Observation")
        shoot("pump-alarm-note.png")
    }

    /**
     * The debug hook for device check D9: the rule profile switched to immersive VR and back. Each switch makes new
     * limits and a new host, which checks and shows the current view again, with the kit's trend.
     */
    @Test fun theRuleProfileHookShowsTheViewAgain() {
        showApp()
        go("Details", "Outlet temperature")
        rule.onAllNodes(hasText("Rising for 30 min")).assertCountEquals(0)
        for (profile in listOf("ImmersiveVR", "IndustrialGlasses")) {
            broadcast(android.content.Intent("com.example.pumpalarm.RULE_PROFILE").putExtra("profile", profile))
            rule.waitUntil(10_000) { rule.onAllNodes(hasText("Rule profile: $profile", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(10_000) { rule.onAllNodes(hasText("Outlet temperature", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(hasText("Rising for 30 min")).assertCountEquals(0)
        }
    }

    /** The debug hook for device check D5: the view swaps two seconds after the broadcast. */
    @Test fun theSwapHookSwapsTheView() {
        showApp()
        broadcast(android.content.Intent("com.example.pumpalarm.SWAP_LATER"))
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Swapping the view in 2 s", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(SwapDelayMs + 100)
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Outlet temperature", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun broadcast(intent: android.content.Intent) {
        rule.activity.sendBroadcast(intent.setPackage(rule.activity.packageName))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    /** Presses the button labelled [label] and waits for a view that shows [expect]. */
    private fun go(label: String, expect: String) {
        rule.onNodeWithText(label).performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(expect, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shoot(name: String) {
        rule.waitForIdle()
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        val out = Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
        assertTrue("$name rendered nothing", out.width > 200 && out.height > 200)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
