// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using Xunit;

namespace DataMesh.Xr.Tests.Entity;

/// <summary>Mirrors the Kotlin FixedPoseLocatorTest: EntityFix and FixedPoseLocator.</summary>
public class FixedPoseLocatorTest
{
    private static readonly Pose3 Pump = new(new Vec3(0.5f, 1f, -2f));

    [Fact]
    public void AFixWithoutAPoseMustBeLost()
    {
        Assert.Throws<ArgumentException>(() => new EntityFix(null, null, FixConfidence.Approximate, 0));
        Assert.Throws<ArgumentException>(() => new EntityFix(Pump, new Vec3(-1f, 1f, 1f), FixConfidence.Locked, 0));
        Assert.False(EntityFix.Lost(5).Found);
        Assert.False(new EntityFix(Pump, null, FixConfidence.Lost, 0).Found);
        Assert.True(new EntityFix(Pump, null, FixConfidence.Approximate, 0).Found);
    }

    [Fact]
    public void FixesCompareByValue()
    {
        Assert.Equal(new EntityFix(Pump, new Vec3(1f, 1f, 1f), FixConfidence.Locked, 3), new EntityFix(Pump, new Vec3(1f, 1f, 1f), FixConfidence.Locked, 3));
        Assert.True(new EntityFix(Pump, null, FixConfidence.Locked, 3) == new EntityFix(Pump, null, FixConfidence.Locked, 3));
        Assert.Equal(EntityFix.Lost(3).GetHashCode(), EntityFix.Lost(3).GetHashCode());
        Assert.NotEqual(new EntityFix(Pump, null, FixConfidence.Locked, 3), new EntityFix(Pump, null, FixConfidence.Approximate, 3));
        Assert.True(new EntityFix(Pump, null, FixConfidence.Locked, 3) != EntityFix.Lost(3));
    }

    [Fact]
    public void AnUnknownEntityIsLost()
    {
        var locator = new FixedPoseLocator();
        Assert.Equal("fixed", locator.Kind);
        Assert.Equal(EntityFix.Lost(0), locator.Locate("entity:a"));
        Assert.Equal("twin", new FixedPoseLocator(kind: "twin").Kind);
    }

    [Fact]
    public void ListenersSeeEveryChangeAndNoRepeats()
    {
        var locator = new FixedPoseLocator(new Dictionary<string, EntityFix> { ["a"] = new(Pump, null, FixConfidence.Locked, 1) });
        Assert.Equal(FixConfidence.Locked, locator.Locate("a").Confidence);
        var seen = new List<(string, FixConfidence)>();
        locator.FixChanged += (entity, fix) => seen.Add((entity, fix.Confidence));
        locator.Set("a", new EntityFix(Pump, null, FixConfidence.Locked, 1)); // the same fix: no event
        locator.Set("b", new EntityFix(Pump, null, FixConfidence.Locked, 2));
        locator.Set("a", new EntityFix(Pump, null, FixConfidence.Approximate, 3));
        locator.Remove("a");
        locator.Remove("a"); // already lost: no event
        Assert.Equal(new[] { ("b", FixConfidence.Locked), ("a", FixConfidence.Approximate), ("a", FixConfidence.Lost) }, seen);
        Assert.Equal(EntityFix.Lost(0), locator.Fix("a"));
        Assert.Equal(2L, locator.Fix("b").TimeMs);
    }

    [Fact]
    public void SetAndRemoveFromManyThreads()
    {
        var locator = new FixedPoseLocator();
        Parallel.For(0, 200, i =>
        {
            locator.Set("e" + i, new EntityFix(Pump, null, FixConfidence.Locked, i));
            if (i % 2 == 0) locator.Remove("e" + i);
        });
        Assert.All(Enumerable.Range(0, 200), i => Assert.Equal(i % 2 == 0 ? EntityFix.Lost(0) : new EntityFix(Pump, null, FixConfidence.Locked, i), locator.Locate("e" + i)));
    }
}
