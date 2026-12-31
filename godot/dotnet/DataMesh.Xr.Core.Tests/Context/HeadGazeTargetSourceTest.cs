// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Context;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests.Context;

/// <summary>Mirrors the Kotlin HeadGazeTargetSourceTest: the head-gaze target source over a simulated head turning across entities.</summary>
public class HeadGazeTargetSourceTest
{
    private static readonly DwellConfig Config = new(GraceMs: 150);
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);

    /// <summary>A flat entity facing the head, centred at <paramref name="centre"/> (no buttons, bounds only).</summary>
    private static FarTarget Entity(Vec3 centre, float halfWidthM = 0.3f) =>
        new(new Pose3(centre, Quat.LookRotation(centre - Eye)), Array.Empty<PokeButton>(), new RectM(-halfWidthM, -0.3f, halfWidthM, 0.3f));

    /// <summary>The head's forward at <paramref name="yawDeg"/> degrees to the right of straight ahead (-Z), level.</summary>
    private static Vec3 Direction(float yawDeg)
    {
        float a = yawDeg * MathF.PI / 180f;
        return new Vec3(MathF.Sin(a), 0f, -MathF.Cos(a));
    }

    // Pumps A and B side by side 2 m ahead, meeting straight ahead; C on its own at +45 degrees; a menu panel at -60
    // degrees that is no entity.
    private static readonly FarTarget[] Targets =
    {
        new(new Pose3(new Vec3(-0.3f, 1.6f, -2f)), Array.Empty<PokeButton>(), new RectM(-0.3f, -0.3f, 0.3f, 0.3f)),
        new(new Pose3(new Vec3(0.3f, 1.6f, -2f)), Array.Empty<PokeButton>(), new RectM(-0.3f, -0.3f, 0.3f, 0.3f)),
        Entity(Eye + Direction(45f) * 2f),
        Entity(Eye + Direction(-60f) * 2f),
    };

    private static readonly string?[] Entities = { "entity:pump-a", "entity:pump-b", "entity:pump-c", null };

    private static Pose3 Head(float yawDeg) => new(Eye, Quat.LookRotation(Direction(yawDeg)));

    private static FarHit? Hit(float yawDeg) => FarPointer.HitTest(HeadGazeDwell.Ray(Head(yawDeg)), Targets, Config.MaxDistanceM);

    /// <summary>Feeds one 16 ms frame per yaw from <paramref name="fromMs"/>; returns the targets after each frame.</summary>
    private static List<string?> Feed(HeadGazeTargetSource source, IEnumerable<float> yaws, long fromMs = 0L) =>
        yaws.Select((yaw, k) => source.Update(Hit(yaw), Entities, fromMs + k * 16L)).ToList();

    /// <summary>Yaws from <paramref name="from"/> to <paramref name="to"/> degrees at <paramref name="degPerS"/>, one per 16 ms frame.</summary>
    private static List<float> Sweep(float from, float to, float degPerS = 60f)
    {
        float step = degPerS * 0.016f * (to >= from ? 1f : -1f);
        int n = (int)((to - from) / step);
        return Enumerable.Range(0, n + 1).Select(i => from + i * step).ToList();
    }

    /// <summary>The values in order, each run of equal values once.</summary>
    private static List<string?> Changes(List<string?> values) => values.Where((v, i) => i == 0 || v != values[i - 1]).ToList();

    [Fact]
    public void TheHeadTurningAcrossThreeEntitiesThenOffThemAll()
    {
        var source = new HeadGazeTargetSource(Config);
        var events = new List<string?>();
        source.TargetChanged += events.Add;
        List<string?> seen = Feed(source, Sweep(-30f, 75f));
        Assert.Equal(new string?[] { null, "entity:pump-a", "entity:pump-b", null, "entity:pump-c", null }, Changes(seen));
        Assert.Null(seen[^1]);
        Assert.Null(source.Target);
        Assert.Equal("head", source.Kind);
        // The event fires once per change, never for an unchanged target.
        Assert.Equal(new string?[] { "entity:pump-a", "entity:pump-b", null, "entity:pump-c", null }, events);
    }

    [Fact]
    public void ANewEntityReplacesTheTargetOnlyAfterTheGraceTime()
    {
        var source = new HeadGazeTargetSource(Config);
        // On A from 0 ms: still null at 144 ms, A at 160 ms (the first frame at or after 150 ms).
        List<string?> onA = Feed(source, Enumerable.Repeat(-8f, 12));
        Assert.Null(onA[9]);
        Assert.Equal("entity:pump-a", onA[10]);
        Assert.Equal("entity:pump-a", source.Target);
    }

    [Fact]
    public void JitterOnTheEdgeBetweenTwoEntitiesDoesNotFlicker()
    {
        var source = new HeadGazeTargetSource(Config);
        Feed(source, Enumerable.Repeat(-5f, 20));
        // Half a degree either side of the edge between A and B, every other frame, for two seconds.
        List<string?> jitter = Feed(source, Enumerable.Range(0, 125).Select(i => i % 2 == 0 ? 0.5f : -0.5f), fromMs: 320L);
        Assert.Equal(new string?[] { "entity:pump-a" }, Changes(jitter));
    }

    [Fact]
    public void AShortGapKeepsTheTargetAndALongerOneDropsIt()
    {
        var source = new HeadGazeTargetSource(Config);
        Feed(source, Enumerable.Repeat(8f, 20));
        // 112 ms off every entity (on the menu, which is no entity), then back: B all along.
        List<string?> brief = Feed(source, Enumerable.Repeat(-60f, 7).Concat(Enumerable.Repeat(8f, 10)), fromMs: 320L);
        Assert.Equal(new string?[] { "entity:pump-b" }, Changes(brief));
        // Tracking lost (no hit) for longer than the grace: null.
        string? last = "entity:pump-b";
        for (long t = 600L; t <= 800L; t += 16L) last = source.Update(null, Entities, t);
        Assert.Null(last);
    }

    [Fact]
    public void AGlanceAcrossAnEntityIsNotReported()
    {
        var source = new HeadGazeTargetSource(Config);
        // 200 degrees per second crosses C's 16 degrees in about 80 ms.
        List<string?> glance = Feed(source, Sweep(25f, 70f, degPerS: 200f));
        Assert.Equal(new string?[] { null }, Changes(glance));
    }

    [Fact]
    public void TheHitOfHeadGazeDwellFeedsItToo()
    {
        var dwell = new HeadGazeDwell(Config);
        var source = new HeadGazeTargetSource(Config);
        for (long t = 0L; t < 20 * 16L; t += 16L) source.Update(dwell.Update(Head(45f), Targets, t).Hit, Entities, t);
        Assert.Equal("entity:pump-c", source.Target);
    }

    [Fact]
    public void ResetClearsAtOnce()
    {
        var source = new HeadGazeTargetSource(Config);
        Feed(source, Enumerable.Repeat(45f, 20));
        var events = new List<string?>();
        source.TargetChanged += events.Add;
        source.Reset();
        Assert.Null(source.Target);
        Assert.Equal(new string?[] { null }, events);
        // After a reset the grace time runs again.
        Assert.Null(source.Update(Hit(45f), Entities, 1_000L));
        Assert.Equal("entity:pump-c", source.Update(Hit(45f), Entities, 1_150L));
    }

    [Fact]
    public void AZeroGraceFollowsTheHitAtOnce()
    {
        var source = new HeadGazeTargetSource(new DwellConfig(GraceMs: 0));
        Assert.Equal("entity:pump-a", source.Update(Hit(-8f), Entities, 0L));
        Assert.Null(source.Update(null, Entities, 16L));
    }

    [Fact]
    public void EntityInMapsTheTargetIndex()
    {
        Vec3 point = Vec3.Zero;
        Assert.Equal("b", new FarHit(1, null, point, 1f).EntityIn(new string?[] { "a", "b" }));
        Assert.Null(new FarHit(0, 2, point, 1f).EntityIn(new string?[] { null, "b" }));
        Assert.Null(new FarHit(2, null, point, 1f).EntityIn(new string?[] { "a", "b" }));
        Assert.Null(new FarHit(0, null, point, 1f).EntityIn(Array.Empty<string?>()));
    }
}
