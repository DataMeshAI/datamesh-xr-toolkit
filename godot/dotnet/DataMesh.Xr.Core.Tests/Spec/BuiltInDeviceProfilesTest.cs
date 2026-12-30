// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>The built-in device profiles and the model table, as the Kotlin BuiltInDeviceProfilesTest checks them.</summary>
public class BuiltInDeviceProfilesTest
{
    [Fact]
    public void FiveProfilesWithTheDocumentedIds()
    {
        Assert.Equal(new[] { "xreal-aura", "galaxy-xr", "meta-quest-3", "generic-android-xr", "generic-openxr" }, BuiltInDeviceProfiles.All.Select(p => p.Id));
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All) Assert.Same(p, BuiltInDeviceProfiles.ById(p.Id));
        Assert.Null(BuiltInDeviceProfiles.ById("pico-4-ultra"));
    }

    [Fact]
    public void EveryValueNamesASource()
    {
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All)
        {
            foreach (var v in p.SourcedValues()) Assert.False(string.IsNullOrWhiteSpace(v.Ref), $"{p.Id} {v.Name} has a reference");
            Assert.Equal(p.SourcedValues().Where(v => v.Source is Source.Press or Source.Assumed).Select(v => v.Name), p.UnverifiedValues());
        }
    }

    [Fact]
    public void OnlyTheAuraIsTestedAndOnlyWithTheKotlinLibraries()
    {
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All)
        foreach (XrStack stack in Enum.GetValues<XrStack>())
            Assert.Equal(p.Id == BuiltInDeviceProfiles.XrealAuraId && stack == XrStack.JetpackXr, p.Tier(stack) == SupportTier.Tested);
        Assert.Equal(SupportTier.NotSupported, BuiltInDeviceProfiles.MetaQuest3.Tier(XrStack.JetpackXr));
        Assert.Equal(new[] { XrStack.OpenXrGodot }, BuiltInDeviceProfiles.MetaQuest3.Stack);
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All) Assert.Equal(SupportTier.Expected, p.Tier(XrStack.OpenXrGodot));
    }

    [Fact]
    public void TheGenericProfilesAreConservative()
    {
        DeviceProfile[] known = { BuiltInDeviceProfiles.XrealAura, BuiltInDeviceProfiles.GalaxyXr, BuiltInDeviceProfiles.MetaQuest3 };
        foreach (DeviceProfile g in new[] { BuiltInDeviceProfiles.GenericAndroidXr, BuiltInDeviceProfiles.GenericOpenXr })
        {
            Assert.Equal(DisplayKind.OpticalSeeThrough, g.Display.Kind.Value);
            Assert.Equal(Source.Assumed, g.Display.Kind.Source);
            Assert.All(known, k => Assert.True(g.Comfort.ViewBudgetHDeg!.Value <= k.Comfort.ViewBudgetHDeg!.Value));
            Assert.All(known, k => Assert.True(g.Comfort.MinTargetDeg!.Value >= k.Comfort.MinTargetDeg!.Value));
        }
    }

    [Fact]
    public void TheAurasFieldOfViewIsThePressDiagonalAndDerivedFromIt()
    {
        var d = BuiltInDeviceProfiles.XrealAura.Display;
        Assert.Equal(70.0, d.FovDiagDeg!.Value);
        Assert.Equal(Source.Press, d.FovDiagDeg.Source);
        // Horizontal and vertical: derived from the diagonal and the 16:10 panels, assuming a flat projection.
        double t = Math.Tan(35.0 * Math.PI / 180.0), diag = Math.Sqrt(16.0 * 16.0 + 10.0 * 10.0);
        Assert.Equal(2 * Math.Atan(t * 16 / diag) * 180.0 / Math.PI, d.FovHDeg!.Value, 0.05);
        Assert.Equal(2 * Math.Atan(t * 10 / diag) * 180.0 / Math.PI, d.FovVDeg!.Value, 0.05);
        foreach (var v in new[] { d.FovHDeg, d.FovVDeg! })
        {
            Assert.Equal(Source.Assumed, v.Source);
            Assert.True(v.Note != null && v.Note.Contains("derived") && v.Note.Contains("16:10"));
        }
        // The view budget stays inside the derived field of view.
        var c = BuiltInDeviceProfiles.XrealAura.Comfort;
        Assert.True(c.ViewBudgetHDeg!.Value <= d.FovHDeg.Value && c.ViewBudgetVDeg!.Value <= d.FovVDeg!.Value);
    }

    [Fact]
    public void TheAuraLeavesNearReachToTheRuleProfile()
    {
        Assert.Null(BuiltInDeviceProfiles.XrealAura.Comfort.NearReachM);
        LayoutLimits r = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow();
        Assert.True(r.NearReachM > r.PanelDistanceM.Start);
    }

    [Fact]
    public void EveryGotchaIsAHeadingOfTheGotchasPage()
    {
        string root = Path.GetDirectoryName(Path.GetDirectoryName(UiConformanceTest.UiDir))!;
        string page = File.ReadAllText(Path.Combine(root, "docs", "android-xr-gotchas.md"));
        static string Slug(string h) => Regex.Replace(h.ToLowerInvariant(), "[^a-z0-9 -]", "").Trim().Replace(' ', '-');
        var anchors = Regex.Matches(page, "^#{2,4} (.+)$", RegexOptions.Multiline).Select(m => Slug(m.Groups[1].Value.TrimEnd('\r'))).ToHashSet();
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All)
        {
            Assert.NotEmpty(p.Gotchas);
            foreach (string g in p.Gotchas) Assert.Contains(g, anchors);
            foreach (var v in p.SourcedValues())
            {
                Match m = Regex.Match(v.Ref, @"android-xr-gotchas\.md#([a-z0-9-]+)");
                if (m.Success) Assert.Contains(m.Groups[1].Value, anchors);
            }
        }
    }

    [Fact]
    public void TheModelTableMapsToBuiltInProfiles()
    {
        foreach (DeviceModelEntry e in DeviceModelTable.Entries)
        {
            Assert.NotNull(BuiltInDeviceProfiles.ById(e.ProfileId));
            Assert.Equal(Source.Assumed, e.Source);
        }
        Assert.Equal(BuiltInDeviceProfiles.XrealAuraId, DeviceModelTable.Match("XREAL", "Aura")?.ProfileId);
        Assert.Equal(BuiltInDeviceProfiles.GalaxyXrId, DeviceModelTable.Match("samsung", "SM-X")?.ProfileId);
        Assert.Null(DeviceModelTable.Match("Google", "Pixel"));
        Assert.Null(DeviceModelTable.Match(null, null));
    }

    [Fact]
    public void ToBuilderKeepsEveryValue()
    {
        foreach (DeviceProfile p in BuiltInDeviceProfiles.All)
        {
            DeviceProfile copy = p.ToBuilder().Build();
            Assert.Equal(p.SourcedValues(), copy.SourcedValues(), new TupleComparer());
            Assert.Equal(p.Gotchas, copy.Gotchas);
            Assert.Equal(p.Stack, copy.Stack);
        }
    }

    private sealed class TupleComparer : System.Collections.Generic.IEqualityComparer<(string Name, object? Value, Source Source, string Ref, string? Note)>
    {
        public bool Equals((string Name, object? Value, Source Source, string Ref, string? Note) a, (string Name, object? Value, Source Source, string Ref, string? Note) b) =>
            a.Name == b.Name && a.Source == b.Source && a.Ref == b.Ref && a.Note == b.Note &&
            (a.Value is System.Collections.Generic.IReadOnlyList<string> la && b.Value is System.Collections.Generic.IReadOnlyList<string> lb ? la.SequenceEqual(lb) : Equals(a.Value, b.Value));

        public int GetHashCode((string Name, object? Value, Source Source, string Ref, string? Note) t) => t.Name.GetHashCode();
    }
}
