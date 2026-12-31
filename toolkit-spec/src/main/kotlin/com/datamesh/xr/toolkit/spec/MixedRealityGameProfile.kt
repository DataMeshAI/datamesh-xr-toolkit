// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/** `MixedRealityGame@1` ([RuleProfiles.MixedRealityGame]): kept apart so its values are in one place. */
internal fun mixedRealityGame(): RuleProfile = RuleProfile(
    id = "MixedRealityGame", version = 1, extends = null,
    viewBudgetHDeg = 100.0, viewBudgetVDeg = 80.0, maxCards = 4,
    minTargetDeg = 1.5, minTargetGapDeg = 0.25, minTextArcmin = 24.0, minStrokeArcmin = 1.5,
    panelDistanceM = 0.5..3.0, nearReachM = 0.7,
    centralKeepOutDeg = 10.0, belowBandDeg = 10.0..30.0, largePanelFraction = 0.5,
    defaultSlot = XrUiSlot.BELOW,
    allowFullscreen = false, allowOpaque = true, allowWorld = true,
    consequentialConfirm = XrUiConfirm.CONFIRM,
    levels = XrUiRules.configurable.associateWith { RuleLevel.ERROR } + mapOf(
        XrUiRules.ACT_003 to RuleLevel.WARNING,
        XrUiRules.TGT_002 to RuleLevel.WARNING,
        XrUiRules.CLAIM_001 to RuleLevel.WARNING,
        XrUiRules.ACT_004 to RuleLevel.WARNING,
        // A HUD is often about no entity (a score): anchoring it would be wrong, and probe.cover checks its overlap.
        XrUiRules.ANCHOR_001 to RuleLevel.OFF,
    ),
)
