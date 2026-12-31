// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Linq;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary><c>MixedRealityGame@1</c>, as the Kotlin MixedRealityGameProfileTest checks it (the same JSON string).</summary>
public class MixedRealityGameProfileTest
{
    private static readonly RuleProfile Mr = RuleProfiles.MixedRealityGame;

    private const string Json =
        "{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"MixedRealityGame\",\"version\":1,\"viewBudgetHDeg\":100," +
        "\"viewBudgetVDeg\":80,\"maxCards\":4,\"minTargetDeg\":1.5,\"minTargetGapDeg\":0.25,\"minTextArcmin\":24,\"minStrokeArcmin\":1.5," +
        "\"panelDistanceM\":[0.5,3],\"nearReachM\":0.7,\"centralKeepOutDeg\":10,\"belowBandDeg\":[10,30],\"largePanelFraction\":0.5," +
        "\"defaultSlot\":\"below\",\"allowFullscreen\":false,\"allowOpaque\":true,\"allowWorld\":true,\"consequentialConfirm\":\"confirm\"," +
        "\"rules\":{\"V-ACT-003\":\"warning\",\"V-VOICE-001\":\"error\",\"V-LAYOUT-001\":\"error\",\"V-LAYOUT-002\":\"error\"," +
        "\"V-LAYOUT-003\":\"error\",\"V-LAYOUT-004\":\"error\",\"V-TEXT-001\":\"error\",\"V-TGT-001\":\"error\",\"V-TGT-002\":\"warning\"," +
        "\"V-SEE-001\":\"error\",\"V-CLAIM-001\":\"warning\",\"V-ACT-004\":\"warning\",\"V-ANCHOR-001\":\"off\"}}";

    [Fact]
    public void HasTheDesignedParameters()
    {
        Assert.Equal("MixedRealityGame@1", Mr.Name);
        Assert.Equal(Mr, RuleProfiles.ByName("MixedRealityGame@1"));
        Assert.Equal(4, Mr.MaxCards);
        Assert.Equal(10.0, Mr.CentralKeepOutDeg);
        Assert.True(!Mr.AllowFullscreen && Mr.AllowOpaque && Mr.AllowWorld);
        Assert.Equal(XrUiConfirm.Confirm, Mr.ConsequentialConfirm);
        Assert.Equal(RuleLevel.Error, Mr.LevelOf(XrUiRules.Layout002));
        Assert.Equal(RuleLevel.Error, Mr.LevelOf(XrUiRules.Layout003));
        Assert.Equal(RuleLevel.Warning, Mr.LevelOf(XrUiRules.Act003));
        Assert.Equal(RuleLevel.Warning, Mr.LevelOf(XrUiRules.Tgt002));
        Assert.Equal(RuleLevel.Warning, Mr.LevelOf(XrUiRules.Claim001));
        Assert.Equal(RuleLevel.Warning, Mr.LevelOf(XrUiRules.Act004));
        foreach (string r in XrUiRules.Fixed) Assert.Equal(RuleLevel.Error, Mr.LevelOf(r));
    }

    [Fact]
    public void JsonIsTheSameInBothLanguages()
    {
        Assert.Equal(Json, Mr.ToJson());
        string renamed = Json.Replace("\"id\":\"MixedRealityGame\"", "\"id\":\"MyGame\"");
        Assert.Equal(renamed, RuleProfile.FromJson(renamed).ToJson());
    }

    [Fact]
    public void ConsequentialActionsAreAtLeastConfirmed()
    {
        LayoutLimits limits = LayoutLimits.Of(Mr, null).OrThrow();
        Assert.Equal(XrUiConfirm.None, limits.ConfirmationFor(XrUiConfirm.None, null));
        Assert.Equal(XrUiConfirm.Confirm, limits.ConfirmationFor(XrUiConfirm.Confirm, null));
        Assert.Equal(XrUiConfirm.Hold, limits.ConfirmationFor(XrUiConfirm.Confirm, XrUiConfirm.Hold));
        Assert.Equal(XrUiConfirm.Hold, limits.ConfirmationFor(XrUiConfirm.Hold, null));
    }

    [Fact]
    public void OnOpticalSeeThroughOpaqueBackgroundsGoOff()
    {
        var r = (LimitsResult.Ok)LayoutLimits.Of(Mr, ProfilesTest.Glasses);
        Assert.True(!r.Limits.AllowOpaque && !r.Limits.AllowFullscreen && r.Limits.AllowWorld);
        Assert.Contains(r.Notes, n => n.StartsWith("opaque backgrounds not possible"));
    }
}
