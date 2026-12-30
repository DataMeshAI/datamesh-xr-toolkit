// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUiDoc
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The fade-in of a new view (Robolectric, on the paused clock): a tap on a button of a card still fading in runs
 * nothing; once the card has faded in, a tap runs it. The first view, and [XrUiViewTransition.None], take a tap at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrUiFadeInTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<XrActionCall>()

    private fun show(first: String, transition: XrUiViewTransition? = null): XrUiHost {
        lateinit var host: XrUiHost
        rule.setContent {
            val scope = rememberCoroutineScope()
            host = remember {
                XrUiHost(Pump.actions(calls), Pump.data(), scope, worker = Dispatchers.Unconfined).also { h -> transition?.let { h.transition = it } }
            }
            host.clockMs = { rule.mainClock.currentTime }
            XrUiHostContent(host, Modifier.width(420.dp))
        }
        rule.runOnIdle { host.submit(doc(first)) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
        return host
    }

    private fun doc(name: String) = XrUiDoc.parse(Pump.json(name)).orThrow()

    private fun swap(host: XrUiHost, next: String) {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { host.submit(doc(next)) }
        var frames = 0
        while (rule.runOnUiThread { host.doc?.id } != doc(next).id) {
            check(++frames < 5) { "the new view was not shown" }
            rule.mainClock.advanceTimeByFrame()
        }
        rule.mainClock.advanceTimeByFrame()
    }

    @Test fun aTapOnACardStillFadingInRunsNothing() {
        // From the sensor view (its card on the sensor's anchor) to the note (on pump B's): no card is kept, so it fades.
        val host = show("pump-sensor")
        swap(host, "pump-note")
        rule.onNodeWithText("Save note").performClick()
        rule.mainClock.advanceTimeByFrame()
        assertTrue(calls.isEmpty())
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText("Save note").performClick()
        rule.mainClock.advanceTimeByFrame()
        assertEquals(listOf("view.record"), calls.map { it.actionId })
    }

    @Test fun theFirstViewTakesATapAtOnce() {
        show("pump-note")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Save note").performClick()
        rule.mainClock.advanceTimeByFrame()
        assertEquals(listOf("view.record"), calls.map { it.actionId })
    }

    @Test fun withoutATransitionANewViewTakesATapAtOnce() {
        val host = show("pump-record", XrUiViewTransition.None)
        swap(host, "pump-note")
        rule.onNodeWithText("Save note").performClick()
        rule.mainClock.advanceTimeByFrame()
        assertEquals(listOf("view.record"), calls.map { it.actionId })
    }
}
