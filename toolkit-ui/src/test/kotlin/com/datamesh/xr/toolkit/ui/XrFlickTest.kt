// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A fed drag scrolls an [XrList] (also through its `flick` overload); the flick keeps it going after the release. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrFlickTest {
    @get:Rule val rule = createComposeRule()

    @Test fun fedDragAndFlickScrollTheList() {
        val list = LazyListState()
        lateinit var flick: XrFlickState
        rule.setContent {
            flick = rememberXrFlick(list)
            XrList(Modifier.height(300.dp).xrFlickOverscroll(flick), list) {
                items((1..60).toList()) { XrListItem("Row $it", onClick = {}) }
            }
        }
        rule.mainClock.autoAdvance = false
        var t = 0L; var y = 600f
        rule.runOnIdle { flick.feed(true, y, t) }
        repeat(10) { t += 16; y -= 30f; rule.runOnIdle { flick.feed(true, y, t) }; rule.mainClock.advanceTimeByFrame() }
        val afterDrag = list.firstVisibleItemIndex
        assertTrue("the drag scrolled: $afterDrag", afterDrag > 0)
        rule.runOnIdle { flick.feed(false, y, t) }
        repeat(30) { rule.mainClock.advanceTimeByFrame() }
        assertTrue("the flick glided on", list.firstVisibleItemIndex > afterDrag)
    }

    @Test fun xrListTakesTheFlickStateDirectly() {
        val list = LazyListState()
        lateinit var flick: XrFlickState
        rule.setContent {
            flick = rememberXrFlick(list)
            XrList(Modifier.height(300.dp), flick = flick) {
                items((1..60).toList()) { XrListItem("Row $it", onClick = {}) }
            }
        }
        rule.mainClock.autoAdvance = false
        var t = 0L; var y = 600f
        rule.runOnIdle { flick.feed(true, y, t) }
        repeat(10) { t += 16; y -= 30f; rule.runOnIdle { flick.feed(true, y, t) }; rule.mainClock.advanceTimeByFrame() }
        assertTrue("the drag scrolled the list it was given", list.firstVisibleItemIndex > 0)
    }
}
