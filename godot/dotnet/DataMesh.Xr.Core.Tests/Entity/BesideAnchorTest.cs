// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests.Entity;

/// <summary>Mirrors the BesideAnchor part of the Kotlin EntityAnchoringTest, with the same numbers.</summary>
[Collection(AllocationCollection.Name)]
public class BesideAnchorTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);
    private static readonly Vec3 PumpAt = new(0f, 1.0f, -2.5f);
    private static readonly Vec3 PumpSize = new(0.6f, 0.9f, 0.6f);

    internal static Pose3 Head(float yawDeg, float pitchDeg = 0f) =>
        new(Eye, Quat.AxisAngle(Vec3.Up, KMath.Rad(yawDeg)) * Quat.AxisAngle(Vec3.Right, KMath.Rad(pitchDeg)));

    internal static EntityFix Fix(FixConfidence c = FixConfidence.Locked, Vec3? at = null, bool noExtent = false) =>
        new(new Pose3(at ?? PumpAt), noExtent ? null : PumpSize, c, 0);

    /// <summary>Yaw of <paramref name="p"/> seen from the eye, degrees, positive to the left.</summary>
    private static float YawOf(Vec3 p) => KMath.Deg(KMath.Atan2(-(p.X - Eye.X), -(p.Z - Eye.Z)));

    /// <summary>The angular half width of a card <paramref name="w"/> wide at <paramref name="p"/>, seen from the eye (degrees).</summary>
    private static float HalfDeg(float w, Vec3 p) => KMath.Deg(KMath.Atan2(w / 2, KMath.Hypot(p.X - Eye.X, p.Z - Eye.Z)));

    [Fact]
    public void TheCardSitsBesideTheEntityAndDoesNotCoverIt()
    {
        var beside = new BesideAnchor(new BesideAnchorConfig(gapDeg: 2f, minDistanceM: 1f, maxDistanceM: 2f));
        Pose3 card = beside.Update(Head(0f), Fix(), 0.4f)!.Value;
        Vec3 p = card.Position;
        Assert.Equal(2f, p.DistanceTo(Eye), 1e-3f); // the pump is 2.6 m away; the card is held at 2 m
        Assert.True(beside.OnRight);
        Assert.True(p.X > 0f);
        // Level with the pump's centre.
        Assert.Equal(KMath.Deg(KMath.Atan2(PumpAt.Y - Eye.Y, 2.5f)), KMath.Deg(KMath.Atan2(p.Y - Eye.Y, KMath.Hypot(p.X, p.Z))), 0.05f);
        // The gap between the pump's near edge and the card's edge, as seen from the eye, is the configured 2 degrees.
        float pumpEdge = KMath.Deg(KMath.Atan2(0.3f, 2.2f));
        float cardEdge = MathF.Abs(YawOf(p)) - HalfDeg(0.4f, p);
        Assert.Equal(2f, cardEdge - pumpEdge, 0.05f);
        // Facing the eye about +Y.
        Vec3 face = card.Rotation.Rotate(new Vec3(0f, 0f, 1f));
        Assert.Equal(0f, face.Y, 1e-4f);
        Vec3 toEye = Eye - p;
        Assert.True(face.Dot(new Vec3(toEye.X, 0f, toEye.Z).Normalized()) > 0.999f);
    }

    [Fact]
    public void TheCardChangesSidesOnlyWhenItMustAndThenStays()
    {
        var beside = new BesideAnchor(new BesideAnchorConfig(maxYawFromGazeDeg: 27.5f));
        // Pump 20 degrees to the right of a head looking ahead: on its right the card would be beyond 27.5 degrees.
        var at = new Vec3(2.5f * KMath.Sin(KMath.Rad(20f)), 1.6f, -2.5f * KMath.Cos(KMath.Rad(20f)));
        Vec3 p = beside.Update(Head(0f), Fix(at: at), 0.4f)!.Value.Position;
        Assert.False(beside.OnRight);
        Assert.True(YawOf(p) > YawOf(at)); // left of the pump
        // Turning to face the pump does not swap it back: it stays on the left.
        beside.Update(Head(-20f), Fix(at: at), 0.4f);
        Assert.False(beside.OnRight);
        beside.Reset();
        beside.Update(Head(-20f), Fix(at: at), 0.4f);
        Assert.True(beside.OnRight);
    }

    [Fact]
    public void ANearCardKeepsTheGap()
    {
        var beside = new BesideAnchor(new BesideAnchorConfig(minDistanceM: 1f, maxDistanceM: 1.2f));
        Vec3 p = beside.Update(Head(0f), Fix(at: new Vec3(0f, 1.6f, -4f)), 0.4f)!.Value.Position;
        Assert.Equal(1.2f, p.DistanceTo(Eye), 1e-3f);
        float pumpEdge = KMath.Deg(KMath.Atan2(0.3f, 3.7f));
        Assert.True(MathF.Abs(YawOf(p)) - HalfDeg(0.4f, p) > pumpEdge + 1.9f);
    }

    [Fact]
    public void AnEntityWithoutAnExtentUsesTheDefault()
    {
        var small = new BesideAnchor(new BesideAnchorConfig(defaultExtentM: 0.1f));
        var large = new BesideAnchor(new BesideAnchorConfig(defaultExtentM: 0.8f));
        float a = MathF.Abs(YawOf(small.Update(Head(0f), Fix(noExtent: true), 0.4f)!.Value.Position));
        float b = MathF.Abs(YawOf(large.Update(Head(0f), Fix(noExtent: true), 0.4f)!.Value.Position));
        Assert.True(b > a + 5f, $"{a} {b}");
    }

    [Fact]
    public void ALostEntityGivesNoPoseAndTheChainStepPassesThrough()
    {
        var beside = new BesideAnchor();
        Assert.Null(beside.Update(Head(0f), EntityFix.Lost(0), 0.4f));
        EntityFix? current = null;
        var chain = new SolverChain(new[] { beside.Step(0.4f, () => current) }, halfLifeMs: 0f);
        var start = new Pose3(new Vec3(1f, 1f, -1f));
        Assert.Equal(start, chain.Update(new SolverFrame(Head(0f), 0), start));
        current = EntityFix.Lost(5);
        Assert.Equal(start, chain.Update(new SolverFrame(Head(0f), 8), start));
        current = Fix();
        Pose3 placed = chain.Update(new SolverFrame(Head(0f), 16), start);
        Assert.True(placed.Position.X > 0.3f && placed.Position.Z < -1f, placed.ToString());
    }

    [Fact]
    public void AnUpdateAllocatesNothing()
    {
        var beside = new BesideAnchor();
        EntityFix fix = Fix();
        Pose3[] heads = new Pose3[90];
        for (int i = 0; i < heads.Length; i++) heads[i] = Head(i - 45);
        Assert.Equal(0, EntityAllocation.PerCall(i => beside.Update(heads[i % heads.Length], fix, 0.4f)));
        Assert.Equal(0, EntityAllocation.PerCall(i => beside.Update(heads[i % heads.Length], fix, 0.4f, 0.3f)));
    }

    private static EntityFix Small(Vec3 at) => new(new Pose3(at), new Vec3(0.1f, 0.1f, 0.1f), FixConfidence.Locked, 0);

    [Fact]
    public void ACardThatFitsOnNeitherSideSaysSo()
    {
        // The pump straight ahead, a card too wide for 12 degrees either side: it keeps the preferred side, not fitting.
        var beside = new BesideAnchor(new BesideAnchorConfig(maxYawFromGazeDeg: 12f));
        Assert.True(beside.Fits);
        Assert.NotNull(beside.Update(Head(0f), Fix(at: new Vec3(0f, 1.6f, -2.5f)), 0.4f));
        Assert.True(beside.OnRight);
        Assert.False(beside.Fits);
        // A narrow one fits.
        beside.Update(Head(0f), Small(new Vec3(0f, 1.6f, -2.5f)), 0.05f);
        Assert.True(beside.Fits);
        // A lost entity: nothing to fit.
        Assert.Null(beside.Update(Head(0f), EntityFix.Lost(0), 0.4f));
        Assert.True(beside.Fits);
    }

    [Fact]
    public void TheCardsHeightIsCheckedUpAndDown()
    {
        // The pump 20 degrees below a level gaze, a card 0.3 m tall at 2 m (about 4.3 degrees half height).
        var at = new Vec3(0f, 1.6f - 2.5f * KMath.Tan(KMath.Rad(20f)), -2.5f);
        var beside = new BesideAnchor(new BesideAnchorConfig(maxPitchFromGazeDeg: 20f, maxDistanceM: 2f));
        beside.Update(Head(0f), Small(at), 0.2f, 0.3f);
        Assert.False(beside.Fits);
        // Looking at the pump, the card is level with the gaze.
        beside.Update(Head(0f, -20f), Small(at), 0.2f, 0.3f);
        Assert.True(beside.Fits);
        // Without a height (the three-argument update) only the centre counts: 20 degrees is within 20.5.
        var loose = new BesideAnchor(new BesideAnchorConfig(maxPitchFromGazeDeg: 20.5f, maxDistanceM: 2f));
        loose.Update(Head(0f), Small(at), 0.2f);
        Assert.True(loose.Fits);
    }

    [Fact]
    public void TheHalfLimitIsTheFieldOfViewsLessAMarginOrTheBudgets()
    {
        Assert.Equal(61.4f / 2 - 1f, BesideAnchorConfig.HalfLimitDeg(61.4, 55.0), 1e-4f);
        Assert.Equal(27.5f, BesideAnchorConfig.HalfLimitDeg(null, 55.0), 1e-4f);
    }

    [Fact]
    public void TheConfigRefusesBadThresholds()
    {
        Assert.Throws<ArgumentException>(() => new BesideAnchorConfig(minDistanceM: 0f));
        Assert.Throws<ArgumentException>(() => new BesideAnchorConfig(minDistanceM: 2f, maxDistanceM: 1f));
        Assert.Throws<ArgumentException>(() => new BesideAnchorConfig(gapDeg: -1f));
        Assert.Throws<ArgumentException>(() => new BesideAnchorConfig(maxYawFromGazeDeg: 0f));
        Assert.Throws<ArgumentException>(() => new BesideAnchorConfig(maxPitchFromGazeDeg: 0f));
    }
}

/// <summary>Bytes allocated per call, after a warm-up; run in the allocation collection so nothing else runs alongside.</summary>
internal static class EntityAllocation
{
    public static double PerCall(Action<int> call, int calls = 2000)
    {
        for (int i = 0; i < 100; i++) call(i);
        GC.Collect();
        GC.WaitForPendingFinalizers();
        GC.Collect();
        long before = GC.GetAllocatedBytesForCurrentThread();
        for (int i = 0; i < calls; i++) call(i);
        return (GC.GetAllocatedBytesForCurrentThread() - before) / (double)calls;
    }
}
