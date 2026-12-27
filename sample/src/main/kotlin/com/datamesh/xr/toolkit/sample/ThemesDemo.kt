// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemes

/**
 * Every theme preset, one at a time: pick a preset and what is behind the panels (black, as an additive display
 * shows it; grey; or a bright room, as a passthrough camera shows it), and the gallery redraws. "Beside Material"
 * shows Material 3 components next to the toolkit's, both themed from the preset by XrMaterialTheme.
 */
@Composable
fun ThemesDemo(modifier: Modifier = Modifier) {
    var preset by rememberSaveable { mutableIntStateOf(0) }
    var backdrop by rememberSaveable { mutableIntStateOf(0) }
    var material by rememberSaveable { mutableStateOf(false) }
    val presets = XrThemes.all
    val backdrops = listOf(R.string.themes_on_black, R.string.themes_on_grey, R.string.themes_on_room)
    Column(modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEachIndexed { i, t ->
                FilterChip(selected = preset == i, onClick = { preset = i }, label = { Text(t.name) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            backdrops.forEachIndexed { i, label ->
                FilterChip(selected = backdrop == i, onClick = { backdrop = i }, label = { Text(stringResource(label)) })
            }
            FilterChip(selected = material, onClick = { material = !material }, label = { Text(stringResource(R.string.themes_beside_material)) })
        }
        val theme = presets[preset.coerceIn(presets.indices)]
        if (material) MaterialSideBySide(theme, backdrop) else ThemeOnBackdrop(theme, backdrop)
    }
}

/** The gallery in [theme] over backdrop [backdrop]: 0 black, 1 mid grey, 2 a bright room ([roomBackdrop]). */
@Composable
internal fun ThemeOnBackdrop(theme: XrTheme, backdrop: Int, modifier: Modifier = Modifier) {
    when (backdrop) {
        0 -> ComponentGallery(modifier, background = Color.Black, themes = listOf(theme))
        1 -> ComponentGallery(modifier, background = Color(0xFF808080), themes = listOf(theme))
        else -> Box(modifier.roomBackdrop()) { ComponentGallery(background = Color.Transparent, themes = listOf(theme)) }
    }
}

/**
 * A stand-in for a passthrough camera feed: a pale wall, a bright window, a dark doorway and a floor. Panels must stay
 * readable over every part of it.
 */
internal fun Modifier.roomBackdrop(): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xFFE4E8EC), 0.62f to Color(0xFFC9B79F), 0.63f to Color(0xFF6E5E4F),
        1f to Color(0xFF3E352D)))
    drawRect(Color(0xFFFAFBFC), topLeft = Offset(size.width * 0.55f, size.height * 0.08f), size = Size(size.width * 0.35f, size.height * 0.3f))
    drawRect(Color(0xFF2A2622), topLeft = Offset(size.width * 0.06f, size.height * 0.3f), size = Size(size.width * 0.18f, size.height * 0.33f))
}
