// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A card panel's view ([rememberCardView], what [XrUiSpatialPanels] puts in each panel) after the host changes: new
 * limits make a new host, and the panel, made once, draws the new host's view with that host's kit bindings, not the
 * kit node's fallback (Robolectric, no SceneCore).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CardViewHostTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aNewHostIsDrawnWithItsOwnKitBindings() {
        val actions = Pump.actions()
        val data = Pump.data()
        val kits = listOf(FakeKit())
        var rule0 by mutableStateOf(RuleProfiles.IndustrialGlasses)
        val hosts = mutableListOf<XrUiHost>()
        rule.setContent {
            val limits = remember(rule0) { LayoutLimits.of(rule0, BuiltInDeviceProfiles.XrealAura).orThrow() }
            val host = rememberTestHost(actions, data, limits, check = XrUiCheck.None, kits = kits)
            // Parsed for each host, as an app loads a view: the new view's nodes are not the old view's.
            LaunchedEffect(host) { hosts += host; host.submit(XrUiDoc.parse(Pump.json("pump-details")).orThrow()) }
            val view = host.current
            val card = rememberCardView(host, view, 0, view?.let { com.datamesh.xr.toolkit.spec.XrUiSizeDp(420.0, 200.0) }, false, Unit)
            AndroidView({ card }, Modifier.size(420.dp, 200.dp))
        }
        rule.waitUntil(5_000) { hosts.size == 1 && hosts[0].current != null }
        rule.waitForIdle()
        rule.onNodeWithTag("kit:industrial.trend").assertExists()
        rule.onNodeWithText("Rising for 30 min").assertDoesNotExist()

        rule.runOnIdle { rule0 = RuleProfiles.ImmersiveVR }
        rule.waitForIdle()
        // Idle makes the new host (waitUntil alone does not apply the change here); the host then prepares its view off
        // the main thread, which idle does not wait for.
        rule.waitUntil(5_000) { hosts.size == 2 && hosts[1].current != null }
        rule.waitForIdle()
        assertNotSame(hosts[0], hosts[1])
        rule.onNodeWithTag("kit:industrial.trend").assertExists()
        rule.onNodeWithText("Rising for 30 min").assertDoesNotExist()
    }
}
