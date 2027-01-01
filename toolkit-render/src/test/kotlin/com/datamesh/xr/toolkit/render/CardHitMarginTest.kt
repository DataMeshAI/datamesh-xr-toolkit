// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The hit margin round a card's panel ([XrUiHost.cardHitMarginDeg]): a press that goes down in it goes to a button only
 * when exactly one button is within the press slop, the nearest by a clear gap; a button that needs a hold still needs
 * its whole hold; a press that moves beyond the slop is cancelled (Robolectric, no SceneCore: the card panel's view as
 * [XrUiSpatialPanels] makes it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CardHitMarginTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<com.datamesh.xr.toolkit.render.XrActionCall>()
    private val size = XrUiSizeDp(640.0, 96.0)
    private val marginDp = 15f
    private val slopDp = (1.0 / XrUiLayout.DEG_PER_DP).toFloat()

    /**
     * The overview's row without its alarm status, whose pulse never lets the test idle: a text, Details and Fill in
     * record, as the pump example's overview lays them out.
     */
    private val overview: XrUiDoc = com.datamesh.xr.toolkit.spec.XrUi.run {
        doc("pump-alarm.overview", card(row(text("Pump B temperature high"), button("Details", action = "view.details"),
            button("Fill in record", action = "view.record"))))
    }

    /** The record's Submit, held to confirm, beside a text. */
    private val record: XrUiDoc = com.datamesh.xr.toolkit.spec.XrUi.run {
        doc("pump-alarm.record", card(row(text("Reading 86.4"), button("Submit", action = "record.submit"))))
    }

    private fun show(view: String) = show(if (view == "pump-overview") overview else record)

    @Volatile private var shown = false

    private fun show(doc: XrUiDoc) {
        val actions = Pump.actions(calls)
        val data = Pump.data()
        rule.setContent {
            val host = rememberTestHost(actions, data, check = XrUiCheck.None)
            LaunchedEffect(host) { host.submit(doc) }
            if (host.current != null) shown = true
            val card = rememberCardView(host, host.current, 0, host.current?.let { size }, false, Unit, marginDp)
            AndroidView({ card }, Modifier.size((size.width + 2 * marginDp).dp, (size.height + 2 * marginDp).dp))
        }
        rule.waitUntil(5_000) { shown }
        rule.waitForIdle()
    }

    /** [label]'s button bounds in the card panel's pixels. */
    private fun bounds(label: String): Rect = rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot

    /** [v] card dp in the panel's pixels: the card is scaled into the test window, as into a panel. */
    private fun dp(v: Float): Float {
        val panel = rule.onNodeWithTag(CARD_PANEL_TAG).fetchSemanticsNode().boundsInRoot
        return v * panel.width / (size.width.toFloat() + 2 * marginDp)
    }

    private fun pressAt(p: Offset, holdMs: Long = 100, moveTo: Offset? = null) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(CARD_PANEL_TAG).performTouchInput { down(p) }
        rule.mainClock.advanceTimeBy(holdMs / 2)
        if (moveTo != null) rule.onNodeWithTag(CARD_PANEL_TAG).performTouchInput { moveTo(moveTo) }
        rule.mainClock.advanceTimeBy(holdMs / 2)
        rule.onNodeWithTag(CARD_PANEL_TAG).performTouchInput { up() }
        rule.mainClock.advanceTimeBy(200)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test fun aPressInTheMarginJustAboveAButtonTapsIt() {
        show("pump-overview")
        val b = bounds("Details")
        // On the card but not on the button, 10 dp above its top (the card's padding): within the slop (about 20 dp) of
        // it alone.
        pressAt(Offset(b.center.x, b.top - dp(10f)))
        rule.runOnIdle { assertEquals(listOf("view.details"), calls.map { it.actionId }) }
    }

    @Test fun aPressBetweenTwoButtonsDoesNothing() {
        show("pump-overview")
        val a = bounds("Details")
        val b = bounds("Fill in record")
        // Above the gap between them, in the margin: both are within the slop, so neither is taken.
        pressAt(Offset((a.right + b.left) / 2, a.top - dp(10f)))
        rule.runOnIdle { assertTrue("${calls.map { it.actionId }}", calls.isEmpty()) }
    }

    @Test fun aPressInTheMarginFarFromAnyButtonDoesNothing() {
        show("pump-overview")
        // The top-left corner of the margin: no button within the slop. The margin keeps the pointer on the card's
        // panel; a card's controls are 24 dp in from its edge, more than the slop.
        pressAt(Offset(dp(4f), dp(4f)))
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun aHoldInTheMarginStillNeedsTheWholeHold() {
        show("pump-record")
        val b = bounds("Submit")
        val p = Offset(b.center.x, b.bottom + dp(8f))   // below Submit, in the card's padding
        pressAt(p, holdMs = 300)
        rule.runOnIdle { assertTrue("a short press submits nothing", calls.isEmpty()) }
        pressAt(p, holdMs = 1_200)
        rule.runOnIdle {
            assertEquals(listOf("record.submit"), calls.map { it.actionId })
            assertEquals(XrUiConfirm.HOLD, calls.single().confirmedBy)
        }
    }

    @Test fun aMarginPressThatMovesBeyondTheSlopIsCancelled() {
        show("pump-overview")
        val b = bounds("Details")
        pressAt(Offset(b.center.x, b.top - dp(10f)), moveTo = Offset(b.center.x, b.top - dp(10f) - dp(slopDp) - dp(30f)))
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun marginsStayUnderHalfTheGapToANeighbour() {
        // Pure: a lone card gets the whole margin; two cards side by side in the row (24 dp apart) get less than half
        // the gap each, so their panels never overlap.
        val limits = com.datamesh.xr.toolkit.spec.LayoutLimits.of(com.datamesh.xr.toolkit.spec.RuleProfiles.IndustrialGlasses,
            com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles.XrealAura).orThrow()
        val head = com.datamesh.xr.toolkit.input.HeadPose.DEFAULT
        val lone = cardMarginsDp(XrUiPlacement.place(XrUiDoc.parse(Pump.json("pump-overview")).orThrow(), limits, head), 0.75f)
        assertEquals(0.75 / XrUiLayout.DEG_PER_DP, lone.single().toDouble(), 0.01)
        val ui = com.datamesh.xr.toolkit.spec.XrUi
        val two = XrUiPlacement.place(ui.doc("v", ui.column(
            ui.card(ui.button("Back", action = "view.overview")),
            ui.card(ui.button("Next", action = "view.details")))), limits, head)
        assertEquals(2, two.cards.size)
        val gapDeg = two.cards[1].leftDeg - two.cards[0].rightDeg
        val m = cardMarginsDp(two, 5f)
        for (x in m) assertTrue("margin ${x * XrUiLayout.DEG_PER_DP} deg, gap $gapDeg deg", x * XrUiLayout.DEG_PER_DP < gapDeg / 2)
    }
}
