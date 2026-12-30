// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUiDoc
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An installed kit's binding is drawn in its card in place of the fallback (Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrUiKitContentTest {
    @get:Rule val rule = createComposeRule()

    private fun show(name: String, kits: List<XrUiKitRenderer>) {
        lateinit var host: XrUiHost
        rule.setContent {
            host = rememberXrUiHost(Pump.actions(), Pump.data(), kits = kits)
            XrUiHostContent(host, Modifier.width(420.dp))
        }
        rule.runOnIdle { host.submit(XrUiDoc.parse(Pump.json(name)).orThrow()) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
    }

    @Test fun drawsTheKitsNodeInsteadOfItsFallback() {
        show("pump-details", listOf(FakeKit()))
        rule.onNodeWithTag("kit:industrial.trend").assertExists()
        rule.onNodeWithText("Rising for 30 min").assertDoesNotExist()
        rule.onNodeWithText("Sensor location").assertIsEnabled()
    }

    @Test fun withoutTheKitDrawsTheFallback() {
        show("pump-details", emptyList())
        rule.onNodeWithTag("kit:industrial.trend").assertDoesNotExist()
        rule.onNodeWithText("Rising for 30 min").assertExists()
    }

    @Test fun sceneContentIsNotDrawnInACard() {
        show("pump-sensor", listOf(FakeKit()))
        rule.onNodeWithTag("kit:industrial.cutaway").assertDoesNotExist()
        rule.onNodeWithText("Cutaway not available", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Temperature sensor").assertExists()
    }
}
