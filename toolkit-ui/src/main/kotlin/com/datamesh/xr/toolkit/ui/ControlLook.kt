// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.XrTheme

/*
 * What the controls (toggle button, checkbox, switch, slider, list item) share: a look derived from the theme's
 * existing tokens, and the pressable button's proximity glow. Additive rule: dark fills, luminous edges, small bright
 * marks (a tick, a thumb), never a large bright fill.
 */

/** Colours of a control in one state, derived from the theme's tokens like [com.datamesh.xr.toolkit.theme.buttonLook]. */
internal data class ControlLook(val fill: Color, val edge: Color, val mark: Color, val content: Color)

/**
 * Off: the TONAL face ([com.datamesh.xr.toolkit.theme.XrColors.tonalFill]) with a visible (meta) outline. On: a dim
 * accent fill, accent edge and mark. Fills are drawn over `buttonBase` when that is not transparent, as buttons are.
 */
internal fun XrTheme.controlLook(checked: Boolean): ControlLook {
    val base = colors.buttonBase
    fun face(c: Color) = if (base.alpha == 0f) c else c.compositeOver(base)
    return if (checked) ControlLook(face(colors.accent.copy(alpha = 0.16f)), colors.accent, colors.accent, colors.textHi)
    else ControlLook(face(colors.tonalFill), colors.meta.copy(alpha = 0.7f), colors.meta, colors.text)
}

/** An outline [width] scaled by the theme's `button.edgeScale` (thicker in the high-contrast preset). */
internal fun XrTheme.edge(width: Dp): Dp = width * button.edgeScale

/**
 * [visual], overridden by a touch or system-pointer press on [interaction]; IDLE when disabled; fully hovered when
 * [focused] (see [focusedOf]) and otherwise idle.
 */
@Composable
internal fun controlVisual(
    visual: PressVisual,
    interaction: MutableInteractionSource,
    enabled: Boolean,
    dragging: Boolean = false,
    focused: Boolean = false,
): PressVisual {
    val touched by interaction.collectIsPressedAsState()
    return when {
        !enabled -> PressVisual.IDLE
        touched || dragging -> PressVisual(PressPhase.PRESSED, 1f, 1f)
        else -> visual.withFocus(focused)
    }
}

/** 0..1 glow strength of [v]: 0 idle, the proximity when near, 1 pressed. */
internal fun glowOf(v: PressVisual): Float = when (v.phase) {
    PressPhase.IDLE -> 0f
    PressPhase.NEAR -> v.proximity.coerceIn(0f, 1f)
    PressPhase.PRESSED -> 1f
}

/** 0..1 press depth of [v] (0 unless pressed). */
internal fun depthOf(v: PressVisual): Float = if (v.phase == PressPhase.PRESSED) v.depth.coerceIn(0f, 1f) else 0f

/**
 * The pressable button's proximity glow behind this element: a soft halo, then a ring of up to [ring] that thickens
 * as [glow] (0..1) grows, with [corner] corners. Drawn, not laid out.
 */
internal fun Modifier.proximityGlow(glow: Float, nearGlow: Color, ring: Dp, corner: CornerSize): Modifier = drawBehind {
    if (glow <= 0f) return@drawBehind
    val r = corner.toPx(size, this)
    drawRoundRect(nearGlow.copy(alpha = nearGlow.alpha * 0.35f * glow), cornerRadius = CornerRadius(r))
    val w = ring.toPx() * (0.4f + 0.6f * glow)
    drawRoundRect(nearGlow.copy(alpha = nearGlow.alpha * glow), topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius((r - w / 2).coerceAtLeast(0f)), style = Stroke(w))
}

/** [edge] blended toward [nearGlow] by [glow]. */
internal fun glowEdge(edge: Color, nearGlow: Color, glow: Float): Color = if (glow > 0f) lerp(edge, nearGlow, glow.coerceIn(0f, 1f)) else edge
