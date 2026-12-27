// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind

/*
 * Keyboard, D-pad and touchpad focus. The toolkit's buttons and controls are Compose clickables, so they already take
 * focus from those inputs and click on Enter or the D-pad centre; here they get a look for it: the hovered look plus a
 * full accent outline in the glow ring. Compose only focuses a clickable outside touch mode, so touch never shows it,
 * and nothing requests focus on its own: with nothing focused every control draws exactly as before.
 */

/** A control's contribution while it has input focus: hovered by [InteractorKind.FOCUS], at full proximity. */
internal val FocusedState: InteractionState =
    InteractionState(hoveredBy = setOf(Interactor(InteractorKind.FOCUS)), proximity = 1f)

/**
 * Reports this element's input focus as an [InteractionState]: hovered by [InteractorKind.FOCUS] (with proximity 1,
 * so a control drawn from [InteractionState.toPressVisual] shows its full hover glow) while it or a child has focus,
 * [InteractionState.IDLE] otherwise. Place it before the focusable modifier (`clickable`, `focusable`) it observes.
 * [onState] is called once at first composition and then on every change. Merge the result with the other sources'
 * states, for example in an [com.datamesh.xr.toolkit.interaction.InteractionRegistry]. The toolkit's own buttons and
 * controls show focus without it.
 */
public fun Modifier.xrFocusState(onState: (InteractionState) -> Unit): Modifier =
    onFocusChanged { onState(if (it.hasFocus) FocusedState else InteractionState.IDLE) }

/** Whether a control with [interaction] has input focus (or [external] says it does), and is [enabled]. */
@Composable
internal fun focusedOf(interaction: InteractionSource, enabled: Boolean, external: Boolean = false): Boolean {
    val focused by interaction.collectIsFocusedAsState()
    return enabled && (focused || external)
}

/** [visual], drawn fully hovered when [focused] and otherwise idle. */
internal fun PressVisual.withFocus(focused: Boolean): PressVisual =
    if (focused && phase == PressPhase.IDLE) PressVisual(PressPhase.NEAR, 1f) else this

/** Whether [state] carries keyboard, D-pad or touchpad focus. */
internal fun InteractionState.focused(): Boolean = hoveredBy(InteractorKind.FOCUS)

/**
 * The focus outline: a [width] stroke in [color] (the theme's accent) just inside this element's bounds, with [corner]
 * corners, drawn behind the content (in the glow ring's room), never laid out. Nothing when not [focused].
 */
internal fun Modifier.focusRing(focused: Boolean, color: Color, width: Dp, corner: CornerSize): Modifier =
    if (!focused) this else drawBehind {
        val w = width.toPx()
        val r = corner.toPx(size, this)
        drawRoundRect(color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius((r - w / 2).coerceAtLeast(0f)), style = Stroke(w))
    }
