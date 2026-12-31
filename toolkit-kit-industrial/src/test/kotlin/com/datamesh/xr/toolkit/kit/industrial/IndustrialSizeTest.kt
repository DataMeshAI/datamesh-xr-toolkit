// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiHostContent
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiLayout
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
 * The kit draws its nodes no larger than [IndustrialSizes] says, so the pump views drawn with the kit stay within the
 * layout estimate the validator and the probe used: each card, at its estimated width, is no taller than its estimate;
 * the kit's buttons are the toolkit's (a 58 dp face at least) and 12 dp apart. At the system's font scale 1 and 1.3.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h1400dp-mdpi")
class IndustrialSizeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun details() = measure("pump-details")
    @Test fun record() = measure("pump-record", 1.0) { it.onUnmatchedSpeech("86.4"); (it.kitBindings.single() as NumberConfirmBinding).correct() }
    @Test fun note() = measure("pump-note", 1.0) { it.onUnmatchedSpeech("Bearing noise at the coupling, louder under load") }

    @Config(fontScale = 1.3f) @Test fun detailsLargeText() = measure("pump-details", 1.3)
    @Config(fontScale = 1.3f) @Test fun recordLargeText() = measure("pump-record", 1.3) { it.onUnmatchedSpeech("86.4") }
    @Config(fontScale = 1.3f) @Test fun noteLargeText() = measure("pump-note", 1.3) { it.onUnmatchedSpeech("Bearing noise") }

    // The longest texts a field shows, at the larger font scale: drawn whole, never cut off.
    @Config(fontScale = 1.3f) @Test fun aFullNoteShowsWhole() =
        measure("pump-note", 1.3, whole = true) { it.onUnmatchedSpeech("Bearing noise at the coupling, louder under load, ".repeat(3).take(120)) }
    @Config(fontScale = 1.3f) @Test fun aRefusalShowsWhole() = measure("pump-record", 1.3, whole = true) { it.onUnmatchedSpeech("-999.5") }
    @Config(fontScale = 1.3f) @Test fun theManualReadingTagShowsWhole() = measure("pump-record", 1.3, whole = true)

    private fun measure(view: String, expectedFontScale: Double = 1.0, whole: Boolean = false, setup: (XrUiHost) -> Unit = {}) {
        val doc = XrUiDoc.parse(Pump.json(view)).orThrow()
        val card = doc.root as XrUiCard
        val fontScale = rule.activity.resources.configuration.fontScale.toDouble()
        assertTrue("font scale $fontScale", kotlin.math.abs(fontScale - expectedFontScale) < 1e-3)
        // With the registry's names: a held button is as wide as its face and the name beside it.
        val actions = Pump.actions()
        val estimate = XrUiLayout.sizeDp(card, fontScale, setOf(IndustrialKit.NAME), IndustrialKit().sizes,
            actions.ids.associateWith { actions.consequenceOf(it)!! }, actions.ids.mapNotNull { id -> actions.nameOf(id)?.let { id to it } }.toMap())
        lateinit var host: XrUiHost
        rule.setContent {
            val kits = remember { listOf(IndustrialKit(Pump.trends(), Pump.Cutaways())) }
            host = rememberXrUiHost(Pump.actions(), Pump.data(), kits = kits)
            XrThemeProvider(XrThemes.Additive) { Box { XrUiHostContent(host, Modifier.width(estimate.width.dp)) } }
        }
        rule.runOnIdle { host.submit(doc) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.runOnIdle { setup(host) }
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val heightDp = root.boundsInRoot.height / density
        assertTrue("$view at $fontScale: drawn $heightDp dp tall, estimated ${estimate.height}", heightDp <= estimate.height + 0.5)
        if (whole) {
            // Every text of the card laid out without being cut off or ellipsised.
            val texts = ArrayList<SemanticsNode>()
            collectTexts(root, texts)
            assertTrue(texts.isNotEmpty())
            for (t in texts) {
                val results = ArrayList<TextLayoutResult>()
                t.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                val r = results.single()
                // Cut off: wider than its room (by more than rounding), taller than its room, or ellipsised.
                val needs = r.multiParagraph.intrinsics.maxIntrinsicWidth / density
                val has = r.layoutInput.constraints.maxWidth / density
                val lines = (0 until r.lineCount).count { r.isLineEllipsized(it) }
                val maxLines = r.layoutInput.maxLines
                val wraps = r.lineCount > 1 && maxLines == 1
                assertTrue("$view: \"${r.layoutInput.text}\" is cut off: needs $needs dp of $has, ${r.lineCount} lines",
                    (needs <= has + 1f || (maxLines > 1 && !wraps)) && lines == 0 && !r.didOverflowHeight)
            }
        }
        val controls = ArrayList<SemanticsNode>()
        collect(root, controls)
        assertTrue(controls.isNotEmpty())
        for (c in controls) {
            val h = c.boundsInRoot.height / density
            assertTrue("$view: a button is $h dp tall", h >= 58f - 0.5f)
        }
        for (a in controls) for (b in controls) {
            if (a === b || a.boundsInRoot.top != b.boundsInRoot.top || b.boundsInRoot.left < a.boundsInRoot.right) continue
            val gap = (b.boundsInRoot.left - a.boundsInRoot.right) / density
            assertTrue("$view: buttons $gap dp apart in a row", gap >= 12f - 0.5f)
        }
    }

    /** The texts outside buttons (a button's label is the toolkit's own, which wraps to two lines). */
    private fun collectTexts(n: SemanticsNode, out: MutableList<SemanticsNode>) {
        if (n.config.getOrNull(SemanticsProperties.Role) == Role.Button) return
        if (n.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null) out += n
        for (c in n.children) collectTexts(c, out)
    }

    private fun collect(n: SemanticsNode, out: MutableList<SemanticsNode>) {
        if (n.config.getOrNull(SemanticsProperties.Role) == Role.Button) out += n
        for (c in n.children) collect(c, out)
    }
}
