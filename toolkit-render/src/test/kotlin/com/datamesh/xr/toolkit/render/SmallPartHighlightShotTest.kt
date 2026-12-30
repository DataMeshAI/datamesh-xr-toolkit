// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.DefaultCaptionDeg
import com.datamesh.xr.toolkit.ui.XrEntityHighlight
import com.datamesh.xr.toolkit.ui.xrHighlightPanel
import java.io.File
import kotlin.math.abs
import kotlin.math.atan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A small part far away, about 1 degree across as seen from the eye (a 0.12 m frame at 6 m): its highlight panel is
 * larger than the frame, the line stays on the frame, the corners are no rounder than half its side, and neither the
 * approximate caption nor a top caption is cut off: both go outside the frame. Written as
 * `render-highlight-small-part.png`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h900dp-hdpi")
class SmallPartHighlightShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val eye = Vec3(0f, 1.6f, 0f)
    private val frame = HighlightFrame.of(
        eye, EntityFix(Pose3(Vec3(0f, 1.6f, -6f)), Vec3(0.08f, 0.08f, 0.08f), FixConfidence.APPROXIMATE, 0), marginM = 0.02f,
    )!!
    private val glow = EntityHighlight.of(HighlightStyle.GLOW, FixConfidence.APPROXIMATE)
    private val top = "Cutaway model, not to scale"

    @Test fun theFrameIsAboutOneDegree() {
        val deg = Math.toDegrees(2.0 * atan(frame.widthM / 2.0 / frame.distanceM))
        assertTrue("$deg degrees", deg in 0.9..1.4)
    }

    @Test fun thePanelGrowsAndTheCaptionsGoOutside() {
        val panel = xrHighlightPanel(frame, glow, topCaption = top)
        assertTrue(panel.captionsOutside)
        assertTrue("wider than the frame: $panel", panel.widthM > frame.widthM * 3)
        assertTrue("taller than the frame: $panel", panel.heightM > frame.heightM * 2)
        assertEquals(frame.pose, panel.pose)
        // A large frame holds its caption inside and only grows by the line's halo.
        val big = HighlightFrame.of(eye, EntityFix(Pose3(Vec3(0f, 1.2f, -3.85f)), Vec3(1.1f, 0.7f, 0.5f), FixConfidence.APPROXIMATE, 0))!!
        val p = xrHighlightPanel(big, EntityHighlight.of(HighlightStyle.OUTLINE, FixConfidence.APPROXIMATE))
        assertFalse(p.captionsOutside)
        assertTrue(p.widthM > big.widthM && p.widthM < big.widthM * 1.05f)
    }

    @Test fun nothingIsCutOff() = drawn(top, "render-highlight-small-part.png")

    @Test fun aVeryLongCaptionWrapsAtItsSize() =
        drawn("Cutaway model of the pump, not to scale: the casing and the discharge are cut open", "render-highlight-small-part-long.png", lines = 2)

    private fun drawn(top: String, shot: String, lines: Int = 1) {
        val panel = xrHighlightPanel(frame, glow, topCaption = top)
        val widthDp = 420f
        val heightDp = widthDp * panel.heightM / panel.widthM
        rule.setContent {
            XrThemeProvider(XrThemes.Additive) {
                Box(Modifier.background(Color.Black).padding(24.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        XrEntityHighlight(glow, panel, Modifier.size(widthDp.dp, heightDp.dp), topCaption = top)
                    }
                }
            }
        }
        rule.waitForIdle()
        for (text in listOf("Approximate position", top)) {
            val node = rule.onNodeWithText(text).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
            val r = results.single()
            // The whole text is drawn: every character on its lines, each line as wide as it needs, nothing cut short.
            assertEquals("\"$text\" is cut off", text.length, r.getLineEnd(r.lineCount - 1))
            for (line in 0 until r.lineCount) {
                assertTrue("\"$text\" line $line is cut off", r.getLineRight(line) - r.getLineLeft(line) <= r.size.width + 1f)
            }
            assertEquals(text, if (text == top) lines else 1, r.lineCount)
            assertFalse(r.didOverflowHeight)
            // Never smaller than captionDeg (0.5 degrees), the readability floor: the panel grows instead.
            val metrics = rule.activity.resources.displayMetrics
            val textPx = r.layoutInput.style.fontSize.value * metrics.density * rule.activity.resources.configuration.fontScale
            val floorPx = frame.sizeForAngleM(DefaultCaptionDeg) * (widthDp * metrics.density / panel.widthM)
            assertTrue("\"$text\" is $textPx px, under the $floorPx px of $DefaultCaptionDeg degrees", textPx >= floorPx * 0.99f)
            val density = rule.activity.resources.displayMetrics.density
            val b = node.boundsInRoot
            assertTrue("\"$text\" inside the panel: $b", b.left >= 24 * density - 1 && b.right <= (24 + widthDp) * density + 1)
        }
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(dir, shot).outputStream().use { crop(bmp).compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The line is on the frame: the accent at the middle of the frame's left edge, centred on the panel.
        val density = root.resources.displayMetrics.density
        val accent = XrThemes.Additive.colors.accent
        val frameWpx = frame.widthM / panel.widthM * widthDp * density
        val cx = (24 + widthDp / 2) * density
        val cy = (24 + heightDp / 2) * density
        val leftX = (cx - frameWpx / 2).toInt()
        fun isAccent(p: Int) = abs((p shr 16 and 0xFF) - (accent.red * 255).toInt()) < 24 &&
            abs((p shr 8 and 0xFF) - (accent.green * 255).toInt()) < 24 && abs((p and 0xFF) - (accent.blue * 255).toInt()) < 24
        assertTrue("the line on the frame's left edge", (-2..2).any { isAccent(bmp.getPixel(leftX + it, cy.toInt())) })
        assertFalse("nothing at the panel's centre", isAccent(bmp.getPixel(cx.toInt(), cy.toInt())))
    }

    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
