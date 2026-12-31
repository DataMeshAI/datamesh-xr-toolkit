// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiHostContent
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of every node of the kit, in its states, and of the pump views drawn with the kit, in the Additive and
 * Passthrough themes, to `toolkit-kit-industrial/build/screenshots` (or `-PkitScreenshots=<dir>`):
 * `kit-industrial-nodes-<theme>.png`, `kit-industrial-3d-<theme>.png` and `kit-industrial-<view>-<theme>.png`. The 3D
 * nodes are shot as the panels the kit puts in the scene (a highlight's outline, a cutaway's focus and caption); the
 * cutaway's swap of models is the app's and cannot be drawn here. Checks that each image drew, that the trend's line
 * is in the accent colour and at least its stroke wide, and that a number is tagged as a manual reading; it does not
 * compare with golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h3200dp-hdpi")
class IndustrialShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val audited = com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck(audit = true)

    @Test fun nodesAdditive() = nodes(XrThemes.Additive)
    @Test fun nodesPassthrough() = nodes(XrThemes.Passthrough)
    @Test fun sceneAdditive() = scene(XrThemes.Additive)
    @Test fun scenePassthrough() = scene(XrThemes.Passthrough)
    @Test fun detailsAdditive() = pumpView("pump-details", XrThemes.Additive)
    @Test fun detailsPassthrough() = pumpView("pump-details", XrThemes.Passthrough)
    @Test fun recordAdditive() = pumpView("pump-record", XrThemes.Additive)
    @Test fun recordPassthrough() = pumpView("pump-record", XrThemes.Passthrough)
    @Test fun noteAdditive() = pumpView("pump-note", XrThemes.Additive)
    @Test fun notePassthrough() = pumpView("pump-note", XrThemes.Passthrough)

    /** One view per host, with [setup] run once it is shown (speech, confirmations). */
    private class Item(val title: String, val json: String, val setup: (XrUiHost) -> Unit = {}) {
        lateinit var host: XrUiHost
    }

    private fun record(range: String = "[0, 150]") = Pump.json("pump-record").replace("[0, 150]", range)

    private fun nodes(theme: XrTheme) {
        val twoLines = Pump.trends().apply { set("pump-b.temp.series", Pump.trend(lines = 2)) }
        val items = listOf(
            Item("trend", Pump.json("pump-details")),
            Item("trend, two lines", Pump.json("pump-details")),
            Item("voice field: empty", Pump.json("pump-note")),
            Item("voice field: heard", Pump.json("pump-note")) { it.onUnmatchedSpeech("Bearing noise at the coupling") },
            Item("voice field: confirmed", Pump.json("pump-note")) { it.onUnmatchedSpeech("Bearing noise"); field(it).confirm() },
            Item("number: empty", record()),
            Item("number: second digit", record()) { it.onUnmatchedSpeech("86.4"); number(it).correct() },
            Item("number: confirmed", record()) { it.onUnmatchedSpeech("86.4"); repeat(3) { _ -> number(it).correct() } },
            Item("number: out of range", record()) { it.onUnmatchedSpeech("186") },
        )
        show(theme, "kit-industrial-nodes", items, { i -> if (i == 1) twoLines else Pump.trends() }) { item -> item.host }
        // Every number is tagged as a manual reading, whatever its state.
        val tagged = rule.onAllNodesWithText("Manual reading", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("${tagged.size} of 4 numbers tagged", tagged.size == 4)
    }

    private fun pumpView(view: String, theme: XrTheme) {
        val items = listOf(Item(view, Pump.json(view)) {
            when (view) {
                "pump-record" -> { it.onUnmatchedSpeech("86.4"); number(it).correct() }
                "pump-note" -> it.onUnmatchedSpeech("Bearing noise at the coupling")
            }
        })
        show(theme, "kit-industrial-$view", items, { Pump.trends() }, titles = false) { it.host }
    }

    private fun show(
        theme: XrTheme,
        name: String,
        items: List<Item>,
        trends: (Int) -> IndustrialTrendData,
        titles: Boolean = true,
        hostOf: (Item) -> XrUiHost,
    ) {
        rule.setContent {
            XrThemeProvider(theme) {
                Box(backdrop(theme).padding(24.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        items.forEachIndexed { i, item ->
                            val kits = androidx.compose.runtime.remember { listOf(IndustrialKit(trends(i), Pump.Cutaways())) }
                            item.host = rememberXrUiHost(limits, Pump.actions(), Pump.data(), check = audited, kits = kits)
                            if (titles) Text(item.title, style = XrType.Meta, color = LocalXrTheme.current.colors.meta)
                            // At the card's estimated width, as a panel in the scene draws it.
                            val card = XrUiDoc.parse(item.json).orThrow().root
                            val actions = Pump.actions()
                            val width = com.datamesh.xr.toolkit.spec.XrUiLayout.sizeDp(card, 1.0, setOf(IndustrialKit.NAME), kits[0].sizes,
                                actions.ids.associateWith { actions.consequenceOf(it)!! },
                                actions.ids.mapNotNull { id -> actions.nameOf(id)?.let { id to it } }.toMap()).width
                            XrUiHostContent(item.host, Modifier.width(width.dp))
                        }
                    }
                }
            }
        }
        rule.runOnIdle { for (item in items) item.host.submit(XrUiDoc.parse(item.json).orThrow()) }
        rule.waitUntil(10_000) { items.all { hostOf(it).doc != null } }
        rule.runOnIdle { for (item in items) item.setup(item.host) }
        rule.waitForIdle()
        // Every view drawn, not only checked: each host's card is laid out before the shot.
        rule.waitUntil(10_000) {
            rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().sumOf { it.boundsInRoot.height.toDouble() } > 100.0 &&
                items.all { it.host.kitBindings.isNotEmpty() || it.host.doc != null }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        save(name, theme)
    }

    private fun scene(theme: XrTheme) {
        lateinit var highlight: XrUiHost
        lateinit var cutaway: XrUiHost
        val eye = Vec3(0f, 1.6f, 0f)
        fun fix(c: FixConfidence) = EntityFix(Pose3(Vec3(0.1f, 0.9f, -4f)), Vec3(0.3f, 0.25f, 0.3f), c, 0)
        val highlightView = Pump.json("pump-sensor").replace(
            """{"type": "industrial.cutaway", "anchor": "a1", "focus": "a2", "mode": "variant",""",
            """{"type": "industrial.highlight", "anchor": "a2", "tone": "alert", "label": "Temperature sensor",""")
        rule.setContent {
            val kits = androidx.compose.runtime.remember { listOf(IndustrialKit(Pump.trends(), Pump.Cutaways())) }
            highlight = rememberXrUiHost(limits, Pump.actions(), Pump.data(), check = audited, kits = kits)
            cutaway = rememberXrUiHost(limits, Pump.actions(), Pump.data(), check = audited, kits = kits)
            XrThemeProvider(theme) {
                Box(backdrop(theme).padding(24.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            for (c in listOf(FixConfidence.LOCKED, FixConfidence.APPROXIMATE)) Panel(highlight, eye, fix(c))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            for (c in listOf(FixConfidence.LOCKED, FixConfidence.APPROXIMATE)) Panel(cutaway, eye, fix(c))
                        }
                    }
                }
            }
        }
        rule.runOnIdle {
            highlight.submit(XrUiDoc.parse(highlightView).orThrow())
            cutaway.submit(XrUiDoc.parse(Pump.json("pump-sensor")).orThrow())
        }
        rule.waitUntil(10_000) { highlight.doc != null && cutaway.doc != null }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        save("kit-industrial-3d", theme)
    }

    /** A highlight's panel as [IndustrialScene] draws it, at the panel's aspect, 220 dp wide. */
    @Composable
    private fun Panel(host: XrUiHost, eye: Vec3, fix: EntityFix) {
        val d = industrialHighlights(host, eye) { fix }.firstOrNull()
        val b = d?.first as? SceneBinding
        if (d == null || b == null) {
            Box(Modifier.size(220.dp, 160.dp))
            return
        }
        val p = d.second.panel
        Box(Modifier.size(220.dp, (220f * p.heightM / p.widthM).dp)) { b.Overlay(d.second) }
    }

    private fun backdrop(theme: XrTheme) = if (theme == XrThemes.Passthrough) {
        Modifier.background(Brush.verticalGradient(listOf(Color(0xFFB9B2A6), Color(0xFF6F7377), Color(0xFF3E4246))))
    } else Modifier.background(Color.Black)

    private fun field(h: XrUiHost) = h.kitBindings.single() as VoiceFieldBinding
    private fun number(h: XrUiHost) = h.kitBindings.single() as NumberConfirmBinding

    private fun save(name: String, theme: XrTheme) {
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = crop(bmp)
        assertTrue("$name rendered nothing", out.width > 200 && out.height > 100)
        if (name == "kit-industrial-nodes") {
            // The first trend's line is drawn in the accent colour, at least its stroke wide somewhere down a column.
            val accent = theme.colors.accent
            fun isAccent(p: Int) = (0..2).all { k ->
                val c = (p shr (8 * k)) and 0xFF
                val e = ((if (k == 2) accent.red else if (k == 1) accent.green else accent.blue) * 255).toInt()
                kotlin.math.abs(c - e) < 24
            }
            val density = root.resources.displayMetrics.density
            val runs = (0 until bmp.width step 3).maxOf { x ->
                var best = 0; var run = 0
                for (y in 0 until (bmp.height / 4)) { if (isAccent(bmp.getPixel(x, y))) { run++; if (run > best) best = run } else run = 0 }
                best
            }
            assertTrue("the trend's line is about ${TrendGeometry.DEFAULT_STROKE_DP} dp wide ($runs px)", runs >= (TrendGeometry.DEFAULT_STROKE_DP * density).toInt() - 1)
        }
        File(dir, "$name-${theme.name}.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The content wraps; cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
