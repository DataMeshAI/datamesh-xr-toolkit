// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin FollowSolverTest: the lazy follow (view cone, distance band, glide), pinning and the near-menu placement.</summary>
public class FollowSolverTest
{
    private static float Rad(float deg) => deg * MathF.PI / 180f;

    internal static Pose3 Head(float x = 0f, float z = 0f, float yawDeg = 0f, float pitchDeg = 0f) =>
        new(new Vec3(x, 1.6f, z), Quat.AxisAngle(Vec3.Up, Rad(yawDeg)) * Quat.AxisAngle(Vec3.Right, Rad(pitchDeg)));

    private static void Eq(Vec3 a, Vec3 b, float tol = 1e-3f)
    {
        Assert.Equal(a.X, b.X, tol);
        Assert.Equal(a.Y, b.Y, tol);
        Assert.Equal(a.Z, b.Z, tol);
    }

    /// <summary>Runs <paramref name="solver"/> for <paramref name="ms"/> at 60 Hz from <paramref name="startMs"/> with a fixed head.</summary>
    private static Pose3 Run(FollowSolver solver, Pose3 h, long startMs, long ms)
    {
        Pose3 p = solver.Pose!.Value;
        for (long t = startMs; t < startMs + ms;) { t += 16; p = solver.Update(h, t); }
        return p;
    }

    [Fact]
    public void TargetIsAheadAndBelowTheHorizonAtTheRestDistance()
    {
        var c = new FollowConfig();
        Pose3 t = new FollowSolver(c).Target(Head());
        float drop = c.DistanceM * MathF.Sin(Rad(c.BelowGazeDeg));
        Eq(new Vec3(0f, 1.6f - drop, -c.DistanceM * MathF.Cos(Rad(c.BelowGazeDeg))), t.Position);
        Assert.Equal(c.DistanceM, t.Position.DistanceTo(Head().Position), 1e-4f);
        Assert.Equal(1f, t.Rotation.Rotate(new Vec3(0f, 0f, 1f)).Z, 1e-4f);
    }

    [Fact]
    public void YawOnlyTargetIgnoresPitchButFollowModeDoesNot()
    {
        Pose3 down = Head(pitchDeg: -40f);
        Assert.Equal(new FollowSolver().Target(Head()).Position.Y, new FollowSolver().Target(down).Position.Y, 1e-4f);
        Assert.True(new FollowSolver(new FollowConfig(YawOnly: false)).Target(down).Position.Y < new FollowSolver().Target(Head()).Position.Y - 0.1f);
    }

    [Fact]
    public void FirstUpdateSnapsToTheTarget()
    {
        var s = new FollowSolver();
        Eq(s.Target(Head()).Position, s.Update(Head(), 0).Position);
        Assert.False(s.CatchingUp);
    }

    [Fact]
    public void SmallTurnsInsideTheConeDoNotMoveIt()
    {
        var s = new FollowSolver();
        Vec3 start = s.Update(Head(), 0).Position;
        Eq(start, Run(s, Head(yawDeg: 20f), 0, 500).Position);
        Assert.False(s.CatchingUp);
    }

    [Fact]
    public void LeavingTheConeCatchesUpAndSettlesAtTheNewTarget()
    {
        var s = new FollowSolver();
        s.Update(Head(), 0);
        Pose3 turned = Head(yawDeg: 50f);
        s.Update(turned, 16);
        Assert.True(s.CatchingUp);
        Eq(s.Target(turned).Position, Run(s, turned, 0, 2000).Position, 0.006f);
        Assert.False(s.CatchingUp);
    }

    [Fact]
    public void GlideHalvesTheGapPerHalfLife()
    {
        var s = new FollowSolver(new FollowConfig(HalfLifeMs: 100f));
        s.Update(Head(), 0);
        Pose3 turned = Head(yawDeg: 90f);
        Vec3 goal = s.Target(turned).Position;
        float gap0 = s.Pose!.Value.Position.DistanceTo(goal);
        s.Update(turned, 0); // trips the cone; dt = 0, no move yet
        s.Update(turned, 100);
        Assert.Equal(gap0 / 2, s.Pose!.Value.Position.DistanceTo(goal), 0.002f);
    }

    [Fact]
    public void WalkingAwayOrUpCloseTripsTheDistanceBand()
    {
        var s = new FollowSolver();
        s.Update(Head(), 0);
        s.Update(Head(z: 0.4f), 16);
        Assert.True(s.CatchingUp);
        var s2 = new FollowSolver();
        s2.Update(Head(), 0);
        s2.Update(Head(z: -0.3f), 16);
        Assert.True(s2.CatchingUp);
    }

    [Fact]
    public void PinnedMenuStaysWhenTheHeadMovesAndFollowsLazilyAfterUnpin()
    {
        var m = new NearMenuPlacement();
        Vec3 start = m.Update(Head(), 0).Position;
        m.SetPinned(true);
        long t = 0;
        for (int i = 0; i < 60; i++) { t += 16; Eq(start, m.Update(Head(x: 1f, yawDeg: 90f), t).Position); }
        Assert.False(m.TogglePin());
        for (int i = 0; i < 200; i++) { t += 16; m.Update(Head(x: 1f, yawDeg: 90f), t); }
        Eq(m.Follow.Target(Head(x: 1f, yawDeg: 90f)).Position, m.Pose!.Value.Position, 0.006f);
    }

    [Fact]
    public void UnpinningInsideTheConeDoesNotJump()
    {
        var m = new NearMenuPlacement(pinned: true);
        Vec3 start = m.Update(Head(), 0).Position;
        m.SetPinned(false);
        Eq(start, m.Update(Head(yawDeg: 10f), 16).Position);
    }

    [Fact]
    public void MoveToPinsWhereDropped()
    {
        var m = new NearMenuPlacement();
        m.Update(Head(), 0);
        var dropped = new Pose3(new Vec3(0.3f, 1.4f, -0.4f));
        m.MoveTo(dropped, 16);
        Assert.True(m.Pinned);
        Eq(dropped.Position, m.Update(Head(yawDeg: 120f), 32).Position);
    }
}
