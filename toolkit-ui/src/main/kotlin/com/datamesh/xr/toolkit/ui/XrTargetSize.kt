// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Minimum sizes for interactive targets. Every toolkit control that can be poked, pinched or tapped is at least
 * [Minimum] in both directions; controls drawn smaller (a checkbox glyph, a slider thumb) keep their look and extend
 * their hit area instead.
 */
public object XrTargetSize {
    /** The smallest interactive target, dp: Android's accessibility minimum for touch targets. */
    public val Minimum: Dp = 48.dp
}

/** Makes this element at least [XrTargetSize.Minimum] (or [min]) wide and tall; larger content is unaffected. */
public fun Modifier.xrMinTargetSize(min: Dp = XrTargetSize.Minimum): Modifier = defaultMinSize(min, min)
