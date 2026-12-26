// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.math.RectDp

/**
 * The hand menu's grid in dp, shared by its drawing (`HandMenu` in toolkit-ui) and the poke hit test (fingertip
 * against button rectangles in the panel's local frame): the same numbers on both sides, so a poke lands on the button
 * drawn there. Origin top-left of the panel, x right, y down (Compose); the panel's centre is (width / 2, height / 2).
 * Button size follows MRTK3's 32 mm hand-menu buttons (about 96 dp at arm's length on Android XR's scale).
 */
public object HandMenuLayout {
    /** A square button's side, dp. */
    public const val ButtonDp: Float = 96f

    /** The gap between buttons, dp. */
    public const val GapDp: Float = 8f

    /** The backplate's padding, dp. */
    public const val PaddingDp: Float = 12f

    /** The most buttons a hand menu shows. */
    public const val MaxButtons: Int = 8

    /** Columns for [count] buttons: 2 up to 4, else 3. */
    public fun columns(count: Int): Int = if (count <= 4) 2 else 3

    /** Rows for [count] buttons. */
    public fun rows(count: Int): Int = if (count <= 0) 0 else (count + columns(count) - 1) / columns(count)

    /** The panel's width (dp) for [count] buttons. */
    public fun width(count: Int): Float = 2 * PaddingDp + columns(count) * ButtonDp + (columns(count) - 1) * GapDp

    /** The panel's height (dp) for [count] buttons. */
    public fun height(count: Int): Float = if (count <= 0) 2 * PaddingDp else 2 * PaddingDp + rows(count) * ButtonDp + (rows(count) - 1) * GapDp

    /** Each button's rectangle, row by row (at most [MaxButtons]). */
    public fun buttons(count: Int): List<RectDp> {
        val n = count.coerceAtMost(MaxButtons)
        val cols = columns(n)
        return List(n) { i ->
            val c = i % cols; val r = i / cols
            val l = PaddingDp + c * (ButtonDp + GapDp); val t = PaddingDp + r * (ButtonDp + GapDp)
            RectDp(l, t, l + ButtonDp, t + ButtonDp)
        }
    }

    /** The index of the button under a point (dp, panel frame), or null. */
    public fun hit(count: Int, x: Float, y: Float): Int? = buttons(count).indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }
}
