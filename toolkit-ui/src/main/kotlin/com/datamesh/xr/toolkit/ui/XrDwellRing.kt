// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * A dwell progress ring: a faint track and an accent arc filling clockwise from the top as [progress] goes 0..1 (from
 * [HeadGazeDwell], `DwellResult.progress`). Draw it over or around the button being looked at; nothing is drawn at 0.
 * Decorative: the button it sits on carries the semantics, so TalkBack does not read the ring.
 *
 * @param progress 0..1.
 * @param modifier the ring's modifier.
 * @param size the ring's diameter.
 * @param strokeWidth the ring's thickness.
 */
@Composable
public fun XrDwellRing(progress: Float, modifier: Modifier = Modifier, size: Dp = 40.dp, strokeWidth: Dp = 4.dp) {
    val colors = LocalXrTheme.current.colors
    val p = progress.coerceIn(0f, 1f)
    Canvas(modifier.size(size)) {
        if (p <= 0f) return@Canvas
        val w = strokeWidth.toPx()
        val d = this.size.minDimension - w
        val topLeft = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
        drawArc(colors.tonalFill, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(w))
        drawArc(colors.accent, -90f, 360f * p, false, topLeft, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
    }
}
