// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * A floating near menu (the MRTK3 near-menu pattern): the hand menu's grid of [PressableButton]s under a grab bar with
 * a pin glyph. Grabbing and pinning are not implemented yet (on the roadmap); the bar is drawn so the panel reads as
 * movable. The grid uses [HandMenuLayout]'s rectangles, shifted down by [GrabBarDp]. [visuals] pairs with [commands]
 * by index.
 */
@Composable
public fun NearMenu(commands: List<XrCommand>, visuals: List<PressVisual>, modifier: Modifier = Modifier) {
    val theme = LocalXrTheme.current
    val shown = commands.take(HandMenuLayout.MaxButtons)
    val n = shown.size
    val w = HandMenuLayout.width(n)
    Box(modifier.size(w.dp, (HandMenuLayout.height(n) + GrabBarDp).dp)
        .xrGlass(theme.colors.backplate, theme.shapes.backplate, theme.colors)) {
        Row(Modifier.fillMaxWidth().height(GrabBarDp.dp).padding(horizontal = HandMenuLayout.PaddingDp.dp),
            verticalAlignment = Alignment.Bottom) {
            Spacer(Modifier.size(12.dp))
            Spacer(Modifier.weight(1f))
            Box(Modifier.padding(bottom = 2.dp).width(40.dp).height(5.dp).background(theme.colors.meta.copy(alpha = 0.7f), RoundedCornerShape(3.dp)))
            Spacer(Modifier.weight(1f))
            // Pin glyph: a ring with a dot.
            Box(Modifier.size(12.dp).border(1.5.dp, theme.colors.meta, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(4.dp).background(theme.colors.meta, CircleShape))
            }
        }
        HandMenuLayout.buttons(n).forEachIndexed { i, r ->
            PressableButton(shown[i], visuals.getOrElse(i) { PressVisual.IDLE },
                Modifier.offset(r.left.dp, (r.top + GrabBarDp).dp), size = r.width.dp)
        }
    }
}

/** The height of the near menu's grab bar above the grid, dp. */
public const val GrabBarDp: Float = 20f
