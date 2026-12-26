// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** The shapes of the Additive preset ([XrThemes.Additive]). */
public object AdditiveShapes {
    /** A card (slate). */
    public val Panel: RoundedCornerShape = RoundedCornerShape(32.dp)

    /** The command dock. */
    public val Dock: RoundedCornerShape = RoundedCornerShape(28.dp)

    /** A button. */
    public val Button: RoundedCornerShape = RoundedCornerShape(22.dp)

    /** The "heard" glow ring around a button, 3 dp outside it. */
    public val ButtonRing: RoundedCornerShape = RoundedCornerShape(25.dp)

    /** A tile. */
    public val Tile: RoundedCornerShape = RoundedCornerShape(16.dp)

    /** A chip. */
    public val Chip: RoundedCornerShape = RoundedCornerShape(8.dp)

    /** A pill. */
    public val Pill: RoundedCornerShape = RoundedCornerShape(16.dp)

    /** A callout. */
    public val Callout: RoundedCornerShape = RoundedCornerShape(14.dp)

    /** A highlight. */
    public val Highlight: RoundedCornerShape = RoundedCornerShape(10.dp)

    /** Media (images, video). */
    public val Media: RoundedCornerShape = RoundedCornerShape(20.dp)
}
