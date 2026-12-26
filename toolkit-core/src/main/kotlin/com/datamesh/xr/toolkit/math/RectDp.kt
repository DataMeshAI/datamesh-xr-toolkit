// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.math

/**
 * A rectangle in dp, in Compose's layout frame (origin top-left, x right, y down).
 *
 * @property left the left edge.
 * @property top the top edge.
 * @property right the right edge.
 * @property bottom the bottom edge.
 */
public data class RectDp(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    /** The width, `right - left`. */
    public val width: Float get() = right - left

    /** The height, `bottom - top`. */
    public val height: Float get() = bottom - top

    /** The horizontal centre. */
    public val centerX: Float get() = (left + right) / 2

    /** The vertical centre. */
    public val centerY: Float get() = (top + bottom) / 2

    /** Whether the point ([x], [y]) lies inside or on the edge of this rectangle. */
    public fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
}
