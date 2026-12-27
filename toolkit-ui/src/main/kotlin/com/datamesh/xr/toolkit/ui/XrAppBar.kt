// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * The layout of [XrAppBar]: a row of square buttons on a glass plate. A far pointer or poke hit test uses the same
 * rectangles ([rects]) as the drawing.
 */
public object XrAppBarLayout {
    /** The side of each button, dp. */
    public const val ButtonDp: Float = 72f

    /** The plate's padding around the buttons, dp. */
    public const val PadDp: Float = 8f

    /** The gap between buttons, dp. */
    public const val GapDp: Float = 8f

    /** How many buttons the bar shows: Adjust (or Done), plus Remove when [removable]. */
    public fun count(removable: Boolean): Int = if (removable) 2 else 1

    /** The plate's width for [count] buttons, dp. */
    public fun widthDp(count: Int): Float = 2 * PadDp + count * ButtonDp + (count - 1).coerceAtLeast(0) * GapDp

    /** The plate's height, dp. */
    public val heightDp: Float get() = 2 * PadDp + ButtonDp

    /** The buttons' rectangles in the plate (dp, top-left origin), left to right: Adjust or Done, then Remove. */
    public fun rects(count: Int): List<RectDp> = List(count) { i ->
        val left = PadDp + i * (ButtonDp + GapDp)
        RectDp(left, PadDp, left + ButtonDp, PadDp + ButtonDp)
    }
}

/**
 * An object's app bar: placed just under a manipulable object (see `AppBarPlacement` in toolkit-solvers), it shows
 * [adjustLabel] while not [adjusting] and [doneLabel] while adjusting, and [removeLabel] when [onRemove] is set.
 * Adjust asks the caller to show the object's bounds handles (`BoundsControl.visible`); Done asks to hide them. The
 * caller holds [adjusting] and supplies every label; the bar draws no text of its own.
 *
 * [visuals] are the buttons' press states from poke or a far pointer, in [XrAppBarLayout.rects] order; touch and the
 * system pointer press them too. TalkBack reads each as a button named by its visible label (Done while adjusting).
 */
@Composable
public fun XrAppBar(
    adjusting: Boolean,
    onAdjustingChange: (Boolean) -> Unit,
    adjustLabel: String,
    doneLabel: String,
    modifier: Modifier = Modifier,
    removeLabel: String? = null,
    onRemove: (() -> Unit)? = null,
    adjustIcon: ImageVector? = null,
    doneIcon: ImageVector? = null,
    removeIcon: ImageVector? = null,
    visuals: List<PressVisual> = emptyList(),
) {
    val theme = LocalXrTheme.current
    val commands = buildList {
        add(if (adjusting) XrCommand(doneLabel, doneIcon, CommandStyle.FILLED) { onAdjustingChange(false) }
        else XrCommand(adjustLabel, adjustIcon, CommandStyle.TONAL) { onAdjustingChange(true) })
        if (onRemove != null && removeLabel != null) add(XrCommand(removeLabel, removeIcon, CommandStyle.DANGER, onClick = onRemove))
    }
    val rects = XrAppBarLayout.rects(commands.size)
    Box(modifier.size(XrAppBarLayout.widthDp(commands.size).dp, XrAppBarLayout.heightDp.dp)
        .xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors)) {
        commands.forEachIndexed { i, c ->
            val r = rects[i]
            ButtonFace(c, visuals.getOrElse(i) { PressVisual.IDLE },
                Modifier.offset(r.left.dp, r.top.dp).size(r.width.dp.coerceAtLeast(XrTargetSize.Minimum)), vertical = true)
        }
    }
}
