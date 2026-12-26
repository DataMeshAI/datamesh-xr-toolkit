// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Colour tokens. On additive displays light is the ink and black is transparent: keep fills dark and edges luminous.
 *
 * @property textHi titles and values.
 * @property text body text.
 * @property meta labels and hints.
 * @property faint idle indicators.
 * @property accent the one accent colour.
 * @property pass positive status.
 * @property warn warning status.
 * @property fail negative status.
 * @property panel card (slate) fill.
 * @property backplate command bar and menu backplate fill.
 * @property edgeHigh the top of the luminous edge.
 * @property edge the middle of the luminous edge (also the TONAL button outline).
 * @property edgeLow the bottom of the luminous edge (also the TONAL button face).
 * @property hairline divider lines.
 * @property nearGlow the glow ring of a button a fingertip is near (MRTK3's "proximity light").
 * @property pressedFill the fill of a button being pressed.
 * @property tonalFill the face of a TONAL button. Defaults to [edgeLow] (the Additive and MRTK3-style look); a theme
 *   with a solid edge (High contrast) sets its own.
 * @property buttonBase drawn under every button face, so a button stays readable where it floats without a backplate.
 *   Transparent by default (additive displays); the Passthrough preset uses its plate colour.
 * @property scrim drawn behind secondary text that sits straight over what is behind the panels (a caption or a hint
 *   with no plate under it) by [com.datamesh.xr.toolkit.ui.xrScrim]. Transparent by default (on an additive display
 *   black is transparent anyway); the Passthrough preset uses a translucent plate, so captions over a camera feed
 *   reach 4.5:1 over mid-grey.
 */
@Immutable
public data class XrColors(
    val textHi: Color,
    val text: Color,
    val meta: Color,
    val faint: Color,
    val accent: Color,
    val pass: Color,
    val warn: Color,
    val fail: Color,
    val panel: Color,
    val backplate: Color,
    val edgeHigh: Color,
    val edge: Color,
    val edgeLow: Color,
    val hairline: Color,
    val nearGlow: Color,
    val pressedFill: Color,
    val tonalFill: Color = edgeLow,
    val buttonBase: Color = Color.Transparent,
    val scrim: Color = Color.Transparent,
)

/**
 * Shape tokens.
 *
 * @property panel cards, slates and dialogs.
 * @property backplate menu backplates.
 * @property button button faces.
 * @property buttonRing the glow ring around a button.
 * @property edgeWidth the width of a surface's luminous edge ([com.datamesh.xr.toolkit.ui.xrGlass]).
 */
@Immutable
public data class XrShapes(
    val panel: RoundedCornerShape,
    val backplate: RoundedCornerShape,
    val button: RoundedCornerShape,
    val buttonRing: RoundedCornerShape,
    val edgeWidth: Dp = 1.5.dp,
)

/**
 * Pressable button tokens.
 *
 * @property size a button's side in a hand or near menu (square, icon above label).
 * @property gap the gap between buttons.
 * @property padding the backplate's padding around the buttons.
 * @property iconSize the icon's size.
 * @property pressDepth how far the face visibly sinks when fully pressed (drawn as scale and shadow, not real depth).
 * @property ring room kept around a button for its glow ring.
 * @property disabledAlpha the opacity of a disabled button.
 * @property edgeScale multiplies every button outline width (1 dp and 1.5 dp by default, see [buttonLook]).
 */
@Immutable
public data class XrButtonTokens(
    val size: Dp,
    val gap: Dp,
    val padding: Dp,
    val iconSize: Dp,
    val pressDepth: Dp,
    val ring: Dp,
    val disabledAlpha: Float,
    val edgeScale: Float = 1f,
)

internal fun additiveTheme() = XrTheme(
    name = "additive",
    colors = XrColors(
        textHi = AdditiveColors.TextHi, text = AdditiveColors.Text, meta = AdditiveColors.Meta, faint = AdditiveColors.Faint,
        accent = AdditiveColors.Accent, pass = AdditiveColors.Pass, warn = AdditiveColors.Warn, fail = AdditiveColors.Fail,
        panel = AdditiveColors.Panel, backplate = AdditiveColors.Dock,
        edgeHigh = AdditiveColors.EdgeHighlight, edge = AdditiveColors.Edge, edgeLow = AdditiveColors.EdgeLow, hairline = AdditiveColors.Hairline,
        nearGlow = AdditiveColors.Accent.copy(alpha = 0.35f), pressedFill = AdditiveColors.Accent.copy(alpha = 0.26f),
    ),
    // AdditiveShapes.Panel / Dock / Button / ButtonRing.
    shapes = XrShapes(RoundedCornerShape(32.dp), RoundedCornerShape(28.dp), RoundedCornerShape(22.dp), RoundedCornerShape(25.dp)),
    button = XrButtonTokens(size = 96.dp, gap = 8.dp, padding = 8.dp, iconSize = 24.dp, pressDepth = 0.dp, ring = 3.dp, disabledAlpha = 0.38f),
)
