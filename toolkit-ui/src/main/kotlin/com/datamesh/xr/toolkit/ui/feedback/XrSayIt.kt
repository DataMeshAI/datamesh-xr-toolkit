// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.xrGlass

/**
 * The See-it-Say-it label: a small pill naming the voice command for a control, for example "Say 'Confirm'" (your
 * whole text, in your app's language). Usually shown by [XrSayIt] while a pointer hovers the control.
 *
 * @param text the label.
 * @param modifier the label's modifier.
 */
@Composable
public fun XrSayItHint(text: String, modifier: Modifier = Modifier) {
    val theme = LocalXrTheme.current
    Box(
        modifier.xrGlass(theme.colors.backplate, RoundedCornerShape(50), theme.colors, theme.shapes.edgeWidth)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(text, style = XrType.Meta, color = theme.colors.meta, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/**
 * Wraps any control ([content]) and shows [hint] ([XrSayItHint]) centred above it while [showHint] is true, fading in
 * and out. The hint floats: it takes no layout space, so showing it never moves anything. Pass whether a poke or ray
 * pointer hovers the control as [showHint].
 *
 * ```kotlin
 * XrSayIt("Say 'Confirm'", showHint = hovered) { PressableButton(...) }
 * ```
 *
 * With an [InteractionState], use the overload that takes it: it shows the hint by [showsSayItHint].
 *
 * The control's own semantics are unchanged; the hint is plain text and is read by TalkBack only while shown.
 *
 * @param hint the hint text.
 * @param showHint whether the hint shows.
 * @param modifier the wrapper's modifier.
 * @param gap the space between the hint and the control.
 * @param content the control.
 */
@Composable
public fun XrSayIt(hint: String, showHint: Boolean, modifier: Modifier = Modifier, gap: Dp = 6.dp, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (showHint) 1f else 0f, label = "sayIt")
    Layout(
        content = {
            Box { content() }
            if (alpha > 0f) XrSayItHint(hint, Modifier.alpha(alpha))
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val control = measurables[0].measure(constraints)
        val label = measurables.getOrNull(1)?.measure(Constraints())
        layout(control.width, control.height) {
            control.place(0, 0)
            label?.place((control.width - label.width) / 2, -label.height - gap.roundToPx(), zIndex = 1f)
        }
    }
}

/**
 * Whether a control in this state shows its See-it-Say-it hint: hovered by a poke fingertip or a far ray, and not
 * disabled. Touch, gaze dwell and voice do not show it.
 */
public fun InteractionState.showsSayItHint(): Boolean =
    !disabled && (hoveredBy(InteractorKind.POKE) || hoveredBy(InteractorKind.FAR_RAY))

/**
 * [XrSayIt] driven by the control's [state]: the hint shows while [showsSayItHint] is true.
 *
 * ```kotlin
 * XrSayIt("Say 'Confirm'", state) { PressableButton(command, state.toPressVisual()) }
 * ```
 *
 * @param hint the hint text.
 * @param state the control's interaction state.
 * @param modifier the wrapper's modifier.
 * @param gap the space between the hint and the control.
 * @param content the control.
 */
@Composable
public fun XrSayIt(hint: String, state: InteractionState, modifier: Modifier = Modifier, gap: Dp = 6.dp, content: @Composable () -> Unit): Unit =
    XrSayIt(hint, state.showsSayItHint(), modifier, gap, content)
