// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The layout estimate is a contract in both directions (docs/spec/validation.md, "Layout estimate"), and the geometry
 * probe places controls by it, since it runs off the main thread where nothing can be measured. This test measures
 * what the renderer actually draws for the three pump views and the fixture with every core node: each card drawn at
 * its estimated width is no taller than its estimate, every button's face is at least the estimate's 58 dp target and
 * every switch 48 dp, with at least 12 dp to its neighbour in a row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h1400dp-mdpi")
class RenderedSizeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun overview() = measure("pump-overview")
    @Test fun details() = measure("pump-details")
    @Test fun sensor() = measure("pump-sensor")
    @Test fun gauge() = measure("gauge-beside")
    @Test fun record() = measure("pump-record")
    @Test fun allNodes() = measure("all-nodes")

    private fun measure(view: String) {
        val doc = XrUiDoc.parse(Pump.json(view)).orThrow()
        val cards = cards(doc)
        val actions = XrActionRegistry()
        for (id in doc.actionIds()) {
            val c = consequence(id)
            actions.register(if (c == com.datamesh.xr.toolkit.spec.XrUiConfirm.NONE) XrAction(id, c) {} else XrAction(id, c, name(id)) {})
        }
        val data = Pump.data()
        lateinit var host: XrUiHost
        val rejected = ArrayList<XrUiRejection>()
        var slot by mutableStateOf(cards.first().first)
        var width by mutableStateOf(0.0)
        rule.setContent {
            host = rememberXrUiHost(actions, data, onRejected = { rejected += it })
            XrThemeProvider(XrThemes.Additive) {
                Box { XrUiHostContent(host, slot, Modifier.width(width.dp)) }
            }
        }
        rule.runOnIdle { host.submit(doc) }
        rule.waitUntil(5_000) { host.doc != null || rejected.isNotEmpty() }
        assertTrue("$rejected", rejected.isEmpty())
        val density = rule.activity.resources.displayMetrics.density
        for ((i, sc) in cards.withIndex()) {
            val (s, card) = sc
            val estimate = XrUiLayout.sizeDp(card, 1.0, emptySet(), null, actions.ids.associateWith { actions.consequenceOf(it)!! },
                actions.ids.mapNotNull { id -> actions.nameOf(id)?.let { id to it } }.toMap())
            // One card at a time: a slot may hold more than one (the pump-sensor view's kit fallback and its card).
            val one = XrUi.doc("${doc.id}.$i", card, doc.kits, doc.anchors)
            rule.runOnIdle { host.submit(one); slot = s; width = estimate.width }
            rule.waitUntil(5_000) { host.doc?.id == one.id || rejected.isNotEmpty() }
            assertTrue("$rejected", rejected.isEmpty())
            rule.waitForIdle()
            val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
            val heightDp = root.boundsInRoot.height / density
            assertTrue("$view $s: drawn ${heightDp} dp tall, estimated ${estimate.height}", heightDp <= estimate.height + 0.5)
            val controls = ArrayList<SemanticsNode>()
            collect(root, controls)
            for (c in controls) {
                // A button's face is the estimate's 58 dp target (64 less its 3 dp ring); a switch's row is 48 dp.
                val min = if (c.config.getOrNull(SemanticsProperties.Role) == Role.Button) 58f else 48f
                val h = c.boundsInRoot.height / density
                assertTrue("$view $s: a control is ${h} dp tall", h >= min - 0.5f)
            }
            for (a in controls) for (b in controls) {
                if (a === b || a.boundsInRoot.top != b.boundsInRoot.top || b.boundsInRoot.left < a.boundsInRoot.right) continue
                val gap = (b.boundsInRoot.left - a.boundsInRoot.right) / density
                assertTrue("$view $s: controls ${gap} dp apart in a row", gap >= 12f - 0.5f)
            }
        }
    }

    // Names as long as the ones an app would register, so the line under each held button is measured.
    private fun name(id: String) = when (id) {
        "record.submit" -> "Submit record"
        "line.stop" -> "Stop the line"
        else -> "Acknowledge alarm"
    }

    private fun consequence(id: String) = when (id) {
        "record.submit", "line.stop" -> com.datamesh.xr.toolkit.spec.XrUiConfirm.HOLD
        "alarm.ack" -> com.datamesh.xr.toolkit.spec.XrUiConfirm.CONFIRM
        else -> com.datamesh.xr.toolkit.spec.XrUiConfirm.NONE
    }

    private fun collect(n: SemanticsNode, out: MutableList<SemanticsNode>) {
        val role = n.config.getOrNull(SemanticsProperties.Role)
        if (role == Role.Button || role == Role.Switch) out += n
        for (c in n.children) collect(c, out)
    }

    /** Each card of [doc] with its slot. */
    private fun cards(doc: XrUiDoc): List<Pair<XrUiSlot, XrUiCard>> {
        val root = doc.root
        val all = if (root is XrUiCard) listOf(root) else root.children.mapNotNull { (if (it is XrUiKitNode) it.fallback else it) as? XrUiCard }
        return all.map { (it.slot ?: XrUiSlot.BELOW) to it }
    }
}
