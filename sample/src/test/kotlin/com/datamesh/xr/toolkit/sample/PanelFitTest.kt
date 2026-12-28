// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A device page's panel never cuts its content off: [FitDp] (inside every `WorldPanel`) draws the content inside the
 * panel's surface at the font scales a headset uses (1.0, 1.2, 1.3), shrinking content that is taller than the panel,
 * and draws fixed-size content (the cards and buttons the toolkit hit-tests) exactly over the surface.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h600dp-xhdpi")
class PanelFitTest {
    @get:Rule val activities = ShotActivities()

    /** The readout with a long page of live values (the hand-menu page's, the longest), at each font scale. */
    @Test fun readoutStaysInsideItsPanel() {
        val lines = listOf(
            "Hands: left tracked, right tracked · head yes",
            "Palm L: facing 111° (shows under 45°, hides over 60°) · open 0.118 m (needs 0.070 m)",
            "Palm R: facing 99° (shows under 45°, hides over 60°) · open 0.113 m (needs 0.070 m)",
            "Hand menu: hidden", "Last click: –",
            "Ray L: (0.14, -0.24, 1.50) → (0.64, 0.23, -0.74)", "Pinch L: 0.048 m (starts under 0.020 m, ends over 0.035 m)",
            "Ray R: (0.19, -0.24, 1.50) → (0.09, 0.06, -0.99)", "Pinch R: 0.047 m (starts under 0.020 m, ends over 0.035 m)",
        )
        for (font in listOf(1f, 1.2f, 1.3f)) {
            // The readout's surface: 855 x 519 px, as SceneCore makes it (1600 px per metre).
            val (surface, drawn) = render(855, 519, font, HudWidthDp, HudHeightDp) { HudContent("Hand tracking on, both hands seen.", lines) }
            assertInside("readout at font scale $font", surface, drawn)
        }
    }

    /** Fixed-size content fills the surface exactly, so the dp rectangles a hit test uses are where it is drawn. */
    @Test fun fixedSizeContentFillsTheSurface() {
        for (font in listOf(1f, 1.3f)) {
            val (surface, drawn) = render(266, 166, font, ObjWidthDp, ObjHeightDp) {
                Box(Modifier.size(ObjWidthDp.dp, ObjHeightDp.dp).background(Color.Gray))
            }
            assertEquals("left", surface.left, drawn.left, 1f); assertEquals("top", surface.top, drawn.top, 1f)
            assertEquals("right", surface.right, drawn.right, 1f); assertEquals("bottom", surface.bottom, drawn.bottom, 1f)
        }
    }

    @Test fun fitScaleShrinksOnlyTallContent() {
        assertEquals(0.5f to 0.5f, fitScale(100, 50, 200, 100, 100))
        val (sx, sy) = fitScale(100, 50, 200, 100, 150)
        assertEquals(0.5f * 100 / 150, sx, 1e-6f); assertEquals(0.5f * 100 / 150, sy, 1e-6f)
    }

    private fun assertInside(what: String, surface: Rect, drawn: Rect) {
        assertTrue("$what: drawn $drawn outside the surface $surface",
            drawn.left >= surface.left - 1 && drawn.top >= surface.top - 1 && drawn.right <= surface.right + 1 && drawn.bottom <= surface.bottom + 1)
    }

    /** [content] in a [FitDp] on a [w] x [h] px surface at font scale [font]: the surface's and the content's bounds. */
    private fun render(w: Int, h: Int, font: Float, widthDp: Float, heightDp: Float, content: @androidx.compose.runtime.Composable () -> Unit): Pair<Rect, Rect> {
        var surface = Rect.Zero
        var drawn = Rect.Zero
        val activity = activities.launch()
        activity.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, font)) {
                val px = with(LocalDensity.current) { w.toDp() to h.toDp() }
                Box(Modifier.size(px.first, px.second).onGloballyPositioned { surface = it.boundsInRoot() }) {
                    FitDp(widthDp, heightDp, swallowInput = false) {
                        Box(Modifier.onGloballyPositioned { drawn = it.boundsInRoot() }) { content() }
                    }
                }
            }
        }
        val looper = shadowOf(Looper.getMainLooper())
        repeat(5) { looper.idleFor(Duration.ofMillis(33)) }
        assertTrue("nothing laid out", surface.width > 0 && drawn.width > 0)
        return surface to drawn
    }
}
