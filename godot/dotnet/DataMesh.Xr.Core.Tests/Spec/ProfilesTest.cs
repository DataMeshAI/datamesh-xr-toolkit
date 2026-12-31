// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>Rule profiles, device profiles and their intersection, as the Kotlin RuleProfileTest and LayoutLimitsTest check them.</summary>
public class ProfilesTest
{
    private static Sourced<double> Assumed(double v) => new(v, Source.Assumed);

    internal static readonly DeviceProfile Glasses = new DeviceProfile.Builder("glasses-stub")
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.OpticalSeeThrough, Source.PlatformDoc))
        .ViewBudgetHDeg(Assumed(55.0)).ViewBudgetVDeg(Assumed(30.0)).MinTargetDeg(Assumed(2.0))
        .FontScale(new(1.3, Source.Measured)).FullSpaceScale(new(1.75, Source.Measured))
        .IndicatorHalfFovHDeg(Assumed(25.0)).IndicatorHalfFovVDeg(Assumed(15.0))
        .Build();

    internal static readonly DeviceProfile Headset = new DeviceProfile.Builder("headset-stub")
        .DisplayKind(new Sourced<DisplayKind>(DisplayKind.VideoPassthrough, Source.PlatformDoc))
        .ViewBudgetHDeg(Assumed(80.0)).MinTargetDeg(Assumed(1.5))
        .Build();

    // Rule profiles.

    [Fact]
    public void BuiltInsHaveTheDesignedParameters()
    {
        RuleProfile ind = RuleProfiles.IndustrialGlasses;
        Assert.Equal("IndustrialGlasses@1", ind.Name);
        Assert.Equal(2, ind.MaxCards);
        Assert.Equal(10.0, ind.CentralKeepOutDeg);
        Assert.Equal(XrUiSlot.Below, ind.DefaultSlot);
        Assert.Equal(XrUiConfirm.Hold, ind.ConsequentialConfirm);
        Assert.True(!ind.AllowFullscreen && !ind.AllowOpaque && !ind.AllowWorld);
        Assert.Equal(RuleLevel.Error, ind.LevelOf(XrUiRules.Act003));
        Assert.Equal(RuleLevel.Warning, ind.LevelOf(XrUiRules.Claim001));

        RuleProfile vr = RuleProfiles.ImmersiveVR;
        Assert.Equal(6, vr.MaxCards);
        Assert.Equal(XrUiConfirm.Confirm, vr.ConsequentialConfirm);
        Assert.True(vr.AllowFullscreen && vr.AllowOpaque && vr.AllowWorld);
        Assert.Equal(RuleLevel.Off, vr.LevelOf(XrUiRules.Layout002));
        Assert.Equal(RuleLevel.Warning, vr.LevelOf(XrUiRules.Tgt002));
        Assert.Equal(RuleLevel.Warning, vr.LevelOf(XrUiRules.Act003));
        foreach (string r in XrUiRules.Fixed) Assert.Equal(RuleLevel.Error, vr.LevelOf(r));
        Assert.Equal(vr, RuleProfiles.ByName("ImmersiveVR@1"));
        Assert.Null(RuleProfiles.ByName("ImmersiveVR@2"));
    }

    [Fact]
    public void TheBuiltInsJsonIsKotlins()
    {
        // As toolkit-spec writes it (checked against the Kotlin output).
        Assert.Equal(
            "{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"IndustrialGlasses\",\"version\":1,\"viewBudgetHDeg\":60,\"viewBudgetVDeg\":35," +
            "\"maxCards\":2,\"minTargetDeg\":2,\"minTargetGapDeg\":0.5,\"minTextArcmin\":30,\"minStrokeArcmin\":2,\"panelDistanceM\":[0.6,2.5]," +
            "\"nearReachM\":0.65,\"centralKeepOutDeg\":10,\"belowBandDeg\":[10,30],\"largePanelFraction\":0.5,\"defaultSlot\":\"below\"," +
            "\"allowFullscreen\":false,\"allowOpaque\":false,\"allowWorld\":false,\"consequentialConfirm\":\"hold\",\"rules\":{\"V-ACT-003\":\"error\"," +
            "\"V-VOICE-001\":\"error\",\"V-LAYOUT-001\":\"error\",\"V-LAYOUT-002\":\"error\",\"V-LAYOUT-003\":\"error\",\"V-LAYOUT-004\":\"error\"," +
            "\"V-TEXT-001\":\"error\",\"V-TGT-001\":\"error\",\"V-TGT-002\":\"error\",\"V-SEE-001\":\"error\",\"V-CLAIM-001\":\"warning\",\"V-ACT-004\":\"error\"," +
            "\"V-ANCHOR-001\":\"warning\"}}",
            RuleProfiles.IndustrialGlasses.ToJson());
    }

    [Fact]
    public void ACustomProfileExtendsABuiltInOne()
    {
        RuleProfile p = RuleProfile.FromJson(
            "{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"SiteGlasses\",\"version\":2,\"extends\":\"IndustrialGlasses@1\",\n" +
            "\"maxCards\":1,\"viewBudgetHDeg\":50,\"rules\":{\"V-TGT-002\":\"warning\",\"V-CLAIM-001\":\"off\"}}");
        Assert.Equal("SiteGlasses@2", p.Name);
        Assert.Equal("IndustrialGlasses@1", p.Extends);
        Assert.Equal(1, p.MaxCards);
        Assert.Equal(50.0, p.ViewBudgetHDeg);
        Assert.Equal(35.0, p.ViewBudgetVDeg);
        Assert.Equal(RuleLevel.Warning, p.LevelOf(XrUiRules.Tgt002));
        Assert.Equal(RuleLevel.Off, p.LevelOf(XrUiRules.Claim001));
        Assert.Equal(RuleLevel.Error, p.LevelOf(XrUiRules.Layout002));
    }

    [Fact]
    public void JsonRoundTrips()
    {
        foreach (RuleProfile p in RuleProfiles.All)
        {
            string renamed = p.ToJson().Replace($"\"id\":\"{p.Id}\"", $"\"id\":\"My{p.Id}\"");
            Assert.Equal(renamed, RuleProfile.FromJson(renamed).ToJson());
        }
        RuleProfile custom = RuleProfile.FromJson("{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"A\",\"version\":1,\"extends\":\"ImmersiveVR@1\"}");
        Assert.Equal(custom, RuleProfile.FromJson(custom.ToJson()));
        // A custom profile can extend another custom one when it is passed as a base.
        RuleProfile b = RuleProfile.FromJson("{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"B\",\"version\":1,\"extends\":\"A@1\",\"maxCards\":3}",
            RuleProfiles.All.Append(custom));
        Assert.Equal(3, b.MaxCards);
        Assert.True(b.AllowWorld);
    }

    [Theory]
    [InlineData("{H,\"id\":\"IndustrialGlasses\",\"extends\":\"IndustrialGlasses@1\"}", "built-in")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"Nope@1\"}", "no profile named")]
    [InlineData("{H,\"id\":\"X\"}", "is required without")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"rules\":{\"V-ACT-002\":\"off\"}}", "always an error")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"rules\":{\"V-NEW-001\":\"error\"}}", "closed")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"rules\":{\"V-CLAIM-001\":\"error\"}}", "heuristic")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"MixedRealityGame@1\",\"rules\":{\"V-ANCHOR-001\":\"error\"}}", "reminder")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"maxCards\":0}", "maxCards")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"maxCards\":1.5}", "whole number")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"panelDistanceM\":[2,1]}", "panelDistanceM")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"consequentialConfirm\":\"none\"}", "confirm or hold")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"defaultSlot\":\"beside-anchor\"}", "beside-anchor")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",\"colour\":\"red\"}", "unknown key")]
    [InlineData("{H,\"id\":\"X\",\"extends\":\"IndustrialGlasses@1\",}", "rule profile:")]
    [InlineData("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"X\",\"version\":1}", "schema")]
    public void BadProfilesAreRefusedWithAReason(string json, string reason)
    {
        json = json.Replace("{H,", "{\"schema\":\"datamesh-xr-rules/1.0\",\"version\":1,");
        ArgumentException e = Assert.ThrowsAny<ArgumentException>(() => RuleProfile.FromJson(json));
        Assert.Contains(reason, e.Message);
    }

    [Fact]
    public void AnchorRuleIsAWarningOrOff()
    {
        Assert.Equal(RuleLevel.Warning, RuleProfiles.IndustrialGlasses.LevelOf(XrUiRules.Anchor001));
        Assert.Equal(RuleLevel.Warning, RuleProfiles.ImmersiveVR.LevelOf(XrUiRules.Anchor001));
        Assert.Equal(RuleLevel.Off, RuleProfiles.MixedRealityGame.LevelOf(XrUiRules.Anchor001));
        // A profile without "extends" written before the rule existed leaves it out: a warning.
        string old = RuleProfiles.IndustrialGlasses.ToJson().Replace("\"id\":\"IndustrialGlasses\"", "\"id\":\"Old\"")
            .Replace(",\"V-ANCHOR-001\":\"warning\"", "");
        Assert.DoesNotContain("V-ANCHOR-001", old);
        Assert.Equal(RuleLevel.Warning, RuleProfile.FromJson(old).LevelOf(XrUiRules.Anchor001));
    }

    [Fact]
    public void RulesAreClosed()
    {
        Assert.Equal(21, XrUiRules.All.Count);
        Assert.Equal(21, XrUiRules.All.Distinct().Count());
        Assert.Throws<ArgumentException>(() => RuleProfiles.IndustrialGlasses.LevelOf("V-NEW-001"));
    }

    // Intersection.

    [Fact]
    public void UpperLimitsTakeTheSmallerValue()
    {
        LayoutLimits l = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Glasses).OrThrow();
        Assert.Equal(55.0, l.ViewBudgetHDeg);
        Assert.Equal(30.0, l.ViewBudgetVDeg);
        Assert.Equal(60.0, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Headset).OrThrow().ViewBudgetHDeg);
        Assert.Equal(2, l.MaxCards);
    }

    [Fact]
    public void LowerLimitsTakeTheLargerValue()
    {
        Assert.Equal(2.0, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Headset).OrThrow().MinTargetDeg);
        Assert.Equal(2.0, LayoutLimits.Of(RuleProfiles.ImmersiveVR, Glasses).OrThrow().MinTargetDeg);
        Assert.Equal(1.5, LayoutLimits.Of(RuleProfiles.ImmersiveVR, Headset).OrThrow().MinTargetDeg);
    }

    [Fact]
    public void AValueOnlyOneSideGivesIsUsed()
    {
        LayoutLimits l = LayoutLimits.Of(RuleProfiles.ImmersiveVR, Headset).OrThrow();
        Assert.Equal(80.0, l.ViewBudgetVDeg);
        Assert.Equal(1.0, l.FontScale);
        Assert.Null(l.IndicatorHalfFovHDeg);
        LayoutLimits g = LayoutLimits.Of(RuleProfiles.ImmersiveVR, Glasses).OrThrow();
        Assert.Equal(25.0, g.IndicatorHalfFovHDeg);
        Assert.Equal(1.75, g.FullSpaceScale);
    }

    [Fact]
    public void RangesIntersectAndDisjointOnesAreIncompatible()
    {
        DeviceProfile d = new DeviceProfile.Builder("d").PanelDistanceM(new(new DoubleRange(1.0, 4.0), Source.VendorSpec)).Build();
        Assert.Equal(new DoubleRange(1.0, 2.5), LayoutLimits.Of(RuleProfiles.IndustrialGlasses, d).OrThrow().PanelDistanceM);
        DeviceProfile far = new DeviceProfile.Builder("far").PanelDistanceM(new(new DoubleRange(3.0, 5.0), Source.VendorSpec)).Build();
        var r = Assert.IsType<LimitsResult.Incompatible>(LayoutLimits.Of(RuleProfiles.IndustrialGlasses, far));
        Assert.StartsWith("panelDistanceM:", Assert.Single(r.Reasons));
        Assert.Throws<InvalidOperationException>(() => r.OrThrow());
    }

    [Fact]
    public void ABudgetSmallerThanTheSmallestViewIsIncompatible()
    {
        DeviceProfile d = new DeviceProfile.Builder("tiny").ViewBudgetHDeg(Assumed(3.0)).ViewBudgetVDeg(Assumed(3.0)).Build();
        var r = Assert.IsType<LimitsResult.Incompatible>(LayoutLimits.Of(RuleProfiles.IndustrialGlasses, d));
        Assert.Equal(new[] { "viewBudgetHDeg", "viewBudgetVDeg" }, r.Reasons.Select(x => x[..x.IndexOf(':')]));
    }

    [Fact]
    public void SwitchesNeedBothSides()
    {
        LayoutLimits vr = LayoutLimits.Of(RuleProfiles.ImmersiveVR, Headset).OrThrow();
        Assert.True(vr.AllowFullscreen && vr.AllowOpaque && vr.AllowWorld);
        LayoutLimits ind = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Headset).OrThrow();
        Assert.False(ind.AllowFullscreen || ind.AllowOpaque || ind.AllowWorld);
    }

    [Fact]
    public void ImmersiveOnSeeThroughIsADowngradeNotAnEmptySet()
    {
        var r = Assert.IsType<LimitsResult.Ok>(LayoutLimits.Of(RuleProfiles.ImmersiveVR, Glasses));
        Assert.False(r.Limits.AllowFullscreen);
        Assert.False(r.Limits.AllowOpaque);
        Assert.True(r.Limits.AllowWorld);
        Assert.Equal(2, r.Notes.Count);
        Assert.StartsWith("fullscreen not possible on optical see-through", r.Notes[0]);
        Assert.Empty(Assert.IsType<LimitsResult.Ok>(LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Glasses)).Notes);
    }

    [Fact]
    public void RuleOnlyValuesAreCopiedAndWithoutADeviceTheRuleApplies()
    {
        LayoutLimits l = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Glasses).OrThrow();
        Assert.Equal(10.0, l.CentralKeepOutDeg);
        Assert.Equal(XrUiSlot.Below, l.DefaultSlot);
        Assert.True(l.SeeThrough);
        LayoutLimits none = LayoutLimits.Of(RuleProfiles.ImmersiveVR, null).OrThrow();
        Assert.Equal(100.0, none.ViewBudgetHDeg);
        Assert.True(none.AllowFullscreen);
        Assert.Null(none.DisplayKind);
        Assert.False(none.SeeThrough);
    }

    [Fact]
    public void UnverifiedDeviceValuesAreFlagged()
    {
        LayoutLimits l = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, Glasses).OrThrow();
        Assert.Equal(new[] { "viewBudgetHDeg", "viewBudgetVDeg" }, l.Unverified);
        DeviceProfile measured = new DeviceProfile.Builder("m").ViewBudgetHDeg(new(50.0, Source.Measured)).Build();
        Assert.Empty(LayoutLimits.Of(RuleProfiles.IndustrialGlasses, measured).OrThrow().Unverified);
    }

    [Fact]
    public void ConsequentialActionsAreRaisedToTheProfilesLevel()
    {
        LayoutLimits ind = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, null).OrThrow();
        LayoutLimits vr = LayoutLimits.Of(RuleProfiles.ImmersiveVR, null).OrThrow();
        Assert.Equal(XrUiConfirm.Hold, ind.ConfirmationFor(XrUiConfirm.Confirm, null));
        Assert.Equal(XrUiConfirm.None, ind.ConfirmationFor(XrUiConfirm.None, null));
        Assert.Equal(XrUiConfirm.Confirm, ind.ConfirmationFor(XrUiConfirm.None, XrUiConfirm.Confirm));
        Assert.Equal(XrUiConfirm.Confirm, vr.ConfirmationFor(XrUiConfirm.Confirm, null));
        Assert.Equal(XrUiConfirm.Hold, vr.ConfirmationFor(XrUiConfirm.Confirm, XrUiConfirm.Hold));
        Assert.Equal(XrUiConfirm.Hold, vr.ConfirmationFor(XrUiConfirm.Hold, XrUiConfirm.None));
    }

    [Fact]
    public void BuilderRefusesBadValues()
    {
        var bad = new List<Action>
        {
            () => new DeviceProfile.Builder(" "),
            () => new DeviceProfile.Builder("x").ViewBudgetHDeg(Assumed(0.0)),
            () => new DeviceProfile.Builder("x").MinTargetGapDeg(Assumed(-1.0)),
            () => new DeviceProfile.Builder("x").PanelDistanceM(new(new DoubleRange(2.0, 1.0), Source.Assumed)),
        };
        foreach (Action a in bad) Assert.Throws<ArgumentException>(a);
    }

    [Fact]
    public void SourcedKeepsItsEvidence()
    {
        var s = new Sourced<double>(70.0, Source.Press, "A4", "diagonal; horizontal not verified");
        Assert.True(s.Unverified);
        Assert.Equal(new Sourced<double>(70.0, Source.Press, "A4", "diagonal; horizontal not verified"), s);
        Assert.Equal("70.0 (press, A4)", s.ToString());
        Assert.False(new Sourced<int>(1, Source.MeasuredRuntime).Unverified);
        DeviceProfile d = new DeviceProfile.Builder("x").FovDiagDeg(s).ResolutionPerEye(new(new PixelSize(1920, 1200), Source.Press)).Build();
        Assert.Equal(new PixelSize(1920, 1200), d.Display.ResolutionPerEye!.Value);
        Assert.Null(d.Display.FovHDeg);
        Assert.True(d.Display.SeeThrough);
        Assert.Equal(Source.Assumed, d.Display.Kind.Source);
    }
}
