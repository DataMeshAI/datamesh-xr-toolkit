// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.solvers.BesideAnchorConfig
import com.datamesh.xr.toolkit.solvers.DirectionalIndicatorConfig
import com.datamesh.xr.toolkit.spec.LayoutLimits

/**
 * The edge-of-view arrow's thresholds for these layout limits: [base] with its half angles replaced by the device
 * profile's indicator half angles ([LayoutLimits.indicatorHalfFovHDeg], [LayoutLimits.indicatorHalfFovVDeg]). A half
 * angle the device does not give (or without a device) keeps [base]'s.
 */
public fun LayoutLimits.directionalIndicatorConfig(base: DirectionalIndicatorConfig = DirectionalIndicatorConfig()): DirectionalIndicatorConfig =
    base.copy(
        halfFovHorizontalDeg = indicatorHalfFovHDeg?.toFloat() ?: base.halfFovHorizontalDeg,
        halfFovVerticalDeg = indicatorHalfFovVDeg?.toFloat() ?: base.halfFovVerticalDeg,
    )

/**
 * The thresholds for a card beside an anchored entity (the `beside-anchor` slot) within these layout limits: the card
 * stays within [LayoutLimits.panelDistanceM] of the eye, and within the device's field of view about the gaze, across
 * and up and down: half the field of view less [LayoutLimits.FOV_EDGE_MARGIN_DEG] on each axis the device profile
 * gives, half the view budget ([LayoutLimits.viewBudgetHDeg], [LayoutLimits.viewBudgetVDeg]) on an axis it does not
 * ([BesideAnchorConfig.halfLimitDeg]). The other values are the caller's.
 */
public fun LayoutLimits.besideAnchorConfig(
    gapDeg: Float = 2f,
    preferRight: Boolean = true,
    defaultExtentM: Float = 0.3f,
): BesideAnchorConfig = BesideAnchorConfig(
    gapDeg = gapDeg,
    minDistanceM = panelDistanceM.start.toFloat(),
    maxDistanceM = panelDistanceM.endInclusive.toFloat(),
    maxYawFromGazeDeg = BesideAnchorConfig.halfLimitDeg(device?.display?.fovHDeg?.value, viewBudgetHDeg),
    preferRight = preferRight,
    defaultExtentM = defaultExtentM,
    maxPitchFromGazeDeg = BesideAnchorConfig.halfLimitDeg(device?.display?.fovVDeg?.value, viewBudgetVDeg),
)
