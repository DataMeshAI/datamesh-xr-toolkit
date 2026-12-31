// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;

namespace DataMesh.Xr.Spec;

/// <summary><c>MixedRealityGame@1</c> (<see cref="RuleProfiles.MixedRealityGame"/>): kept apart so its values are in one place.</summary>
internal static class MixedRealityGameProfile
{
    internal static RuleProfile Create()
    {
        var levels = new Dictionary<string, RuleLevel>(StringComparer.Ordinal);
        foreach (string r in XrUiRules.Configurable) levels[r] = RuleLevel.Error;
        levels[XrUiRules.Act003] = RuleLevel.Warning;
        levels[XrUiRules.Tgt002] = RuleLevel.Warning;
        levels[XrUiRules.Claim001] = RuleLevel.Warning;
        levels[XrUiRules.Act004] = RuleLevel.Warning;
        // A HUD is often about no entity (a score): anchoring it would be wrong, and probe.cover checks its overlap.
        levels[XrUiRules.Anchor001] = RuleLevel.Off;
        return new RuleProfile(
            "MixedRealityGame", 1, null,
            viewBudgetHDeg: 100.0, viewBudgetVDeg: 80.0, maxCards: 4,
            minTargetDeg: 1.5, minTargetGapDeg: 0.25, minTextArcmin: 24.0, minStrokeArcmin: 1.5,
            panelDistanceM: new DoubleRange(0.5, 3.0), nearReachM: 0.7,
            centralKeepOutDeg: 10.0, belowBandDeg: new DoubleRange(10.0, 30.0), largePanelFraction: 0.5,
            defaultSlot: XrUiSlot.Below,
            allowFullscreen: false, allowOpaque: true, allowWorld: true,
            consequentialConfirm: XrUiConfirm.Confirm,
            levels: new ReadOnlyDictionary<string, RuleLevel>(levels));
    }
}
