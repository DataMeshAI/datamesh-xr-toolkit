// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import kotlin.math.atan
import kotlin.math.tan

/**
 * Where a head-anchored panel goes, following Android XR's spatial UI guidance: content centre about 1.75 m away and
 * about 5 degrees below eye level.
 *
 * Scale: at 1 m a dp is 0.868 mm, so at 1.75 m a dp is 0.868 x 1.75 = 1.52 mm. 5 degrees below eye level at 1.75 m is
 * 1750 mm x tan 5 = 153 mm, about 100 dp. That is where the visible card's centre should be.
 *
 * A common layout: the SpatialPanel is taller than the card and transparent (a panel keeps the size it first
 * measured), with the card drawn at its bottom, `clearance` above the panel's bottom edge to leave room for a dock
 * below. The subspace offset moves the panel's centre (y up), so:
 *
 *     card centre = offset - panelHeight / 2 + clearance + cardHeight / 2 = -100 dp
 *     offset      = -100 dp + panelHeight / 2 - clearance - cardHeight / 2
 *
 * The card's height depends on its content; [NominalCardHeight] is a typical short card. Taller cards grow upwards,
 * toward eye level.
 */
public object ArPlacement {
    /** The panel's distance from the eye, metres. */
    public const val DistanceM: Float = 1.75f

    /** Millimetres one dp covers at 1 m on Android XR. */
    public const val MmPerDpAt1m: Float = 0.868f

    /** How far below eye level the card's centre rests, degrees. */
    public const val BelowEyeDeg: Float = 5f

    /** A typical card height, dp. */
    public const val NominalCardHeight: Float = 160f

    /** Millimetres one dp covers at [distanceM]. */
    public fun mmPerDp(distanceM: Float = DistanceM): Float = MmPerDpAt1m * distanceM

    /** Dp below eye level for [degrees] at [distanceM]. */
    public fun dpBelow(degrees: Float = BelowEyeDeg, distanceM: Float = DistanceM): Float =
        (distanceM * 1000f * tan(Math.toRadians(degrees.toDouble())).toFloat()) / mmPerDp(distanceM)

    /** Degrees below eye level of a point [dp] below it at [distanceM]. */
    public fun degreesBelow(dp: Float, distanceM: Float = DistanceM): Float =
        Math.toDegrees(atan((dp * mmPerDp(distanceM) / (distanceM * 1000f)).toDouble())).toFloat()

    /** Vertical subspace offset (dp, up positive) of the panel so the card's centre is [degrees] below eye level. */
    public fun panelOffset(panelHeight: Float, clearance: Float, cardHeight: Float = NominalCardHeight, degrees: Float = BelowEyeDeg): Float =
        -dpBelow(degrees) + panelHeight / 2 - clearance - cardHeight / 2

    /** The card centre's height (dp, up positive) relative to eye level for a panel at [offset]. */
    public fun cardCentre(offset: Float, panelHeight: Float, clearance: Float, cardHeight: Float = NominalCardHeight): Float =
        offset - panelHeight / 2 + clearance + cardHeight / 2

    /**
     * Room under the card for a dock. An Orbiter sits outside the panel's bottom edge and its offset moves it up
     * (y up), so it overlaps the transparent panel by [orbiterOffset]; add the [gap] to keep between card and dock.
     * The dock's own height does not matter: it grows downwards, away from the card.
     */
    public fun barClearance(orbiterOffset: Float, gap: Float): Float = orbiterOffset + gap
}
