// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/**
 * A progress bar: [label] and an optional [valueText] above a thin track. [progress] 0..1 fills it (a dim accent bar,
 * not a bright one); null shows an indeterminate segment sliding along. Not interactive, so it has no voice commands.
 * TalkBack: a progress bar named [label]; [valueText] is read as its state, otherwise the percentage.
 *
 * @param progress 0..1, or null for indeterminate.
 * @param label what is progressing, for example "Download". Required: it is the bar's accessible name even when
 *   [showLabel] is false. Pass localised text (the library ships no UI strings).
 * @param modifier the bar's modifier.
 * @param valueText the value as text, for example "40 %", shown on the right and read as the state.
 * @param showLabel false hides [label] (a compact bar); TalkBack still reads it as the content description.
 */
@Composable
public fun XrProgress(
    progress: Float?,
    label: String,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    showLabel: Boolean = true,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val accent = theme.controlLook(checked = true).mark
    val sweep = if (progress == null) {
        rememberInfiniteTransition(label = "progress").animateFloat(0f, 1f,
            infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart), label = "sweep").value
    } else 0f
    Column(
        modifier.widthIn(min = 120.dp)
            .semantics(mergeDescendants = true) {
                if (!showLabel) contentDescription = label
                valueText?.let { stateDescription = it }
            }
            .then(if (progress == null) Modifier.progressSemantics() else Modifier.progressSemantics(progress.coerceIn(0f, 1f))),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showLabel || valueText != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (showLabel) label else "", style = XrType.Body, color = colors.text, modifier = Modifier.weight(1f, fill = false))
                valueText?.let { Text(it, style = XrType.Meta, color = colors.meta) }
            }
        }
        Box(Modifier.fillMaxWidth().height(6.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(colors.tonalFill, cornerRadius = r)
            drawRoundRect(colors.meta.copy(alpha = 0.35f), cornerRadius = r, style = Stroke(1.dp.toPx()))
            if (progress != null) {
                val w = size.width * progress.coerceIn(0f, 1f)
                if (w > 0f) drawRoundRect(accent.copy(alpha = 0.7f), size = Size(w, size.height), cornerRadius = r)
            } else {
                // A segment a third of the track wide, entering at the left and leaving at the right.
                val seg = size.width / 3
                val start = (-seg + (size.width + seg) * sweep).coerceAtLeast(0f)
                val end = (-seg + (size.width + seg) * sweep + seg).coerceAtMost(size.width)
                if (end > start) drawRoundRect(accent.copy(alpha = 0.7f), Offset(start, 0f), Size(end - start, size.height), r)
            }
        })
    }
}
