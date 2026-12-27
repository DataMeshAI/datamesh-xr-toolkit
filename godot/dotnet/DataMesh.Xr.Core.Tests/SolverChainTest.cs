// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin SolverChainTest (without the surface step, which the C# core does not have).</summary>
public class SolverChainTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);
    private static readonly Pose3 Head = new(Eye);
    private static readonly SolverFrame Frame = new(Head, 0L);
    private static readonly Vec3 Face = new(0f, 0f, 1f);

    private static float Rad(float deg) => deg * MathF.PI / 180f;

    private static void Eq(Vec3 a, Vec3 b, float tol = 1e-3f)
    {
        Assert.Equal(a.X, b.X, tol);
        Assert.Equal(a.Y, b.Y, tol);
        Assert.Equal(a.Z, b.Z, tol);
    }

    [Fact]
    public void FollowTargetIsTheFollowRestSpot()
    {
        var config = new FollowConfig(DistanceM: 0.8f);
        var turned = new Pose3(Eye, Quat.AxisAngle(Vec3.Up, Rad(40f)));
        Pose3 p = PoseSteps.FollowTarget(config)(new Pose3(new Vec3(5f, 5f, 5f)), new SolverFrame(turned, 0L));
        Pose3 expected = new FollowSolver(config).Target(turned);
        Eq(expected.Position, p.Position);
        Eq(expected.Rotation.Rotate(Face), p.Rotation.Rotate(Face));
    }

    [Fact]
    public void FixedDistancePlacesAlongTheLineFromTheEye()
    {
        var goal = new Pose3(new Vec3(0.3f, 1.2f, -0.4f), Quat.AxisAngle(Vec3.Up, Rad(10f)));
        Pose3 p = PoseSteps.FixedDistance(1.5f)(goal, Frame);
        Assert.Equal(1.5f, p.Position.DistanceTo(Eye), 1e-4f);
        Eq((goal.Position - Eye).Normalized(), (p.Position - Eye).Normalized());
        Assert.Equal(goal.Rotation, p.Rotation);
        var turned = new Pose3(Eye, Quat.AxisAngle(Vec3.Up, Rad(90f)));
        Eq(Eye + turned.Forward * 1.5f, PoseSteps.FixedDistance(1.5f)(new Pose3(Eye), new SolverFrame(turned, 0L)).Position);
    }

    [Fact]
    public void FaceUserTurnsTheFaceToTheEye()
    {
        var at = new Vec3(0.5f, 1.0f, -1f);
        Pose3 upright = PoseSteps.FaceUser()(new Pose3(at), Frame);
        Eq(new Vec3(-at.X, 0f, -at.Z).Normalized(), upright.Rotation.Rotate(Face));
        Eq(Vec3.Up, upright.Up);
        Pose3 tilted = PoseSteps.FaceUser(yawOnly: false)(new Pose3(at), Frame);
        Eq((Eye - at).Normalized(), tilted.Rotation.Rotate(Face));
        var atEye = new Pose3(Eye, Quat.AxisAngle(Vec3.Up, Rad(30f)));
        Assert.Equal(atEye, PoseSteps.FaceUser()(atEye, Frame));
        // Straight above the eye: horizontally at the eye, so yaw-only keeps the rotation; the 3D version turns.
        var above = new Pose3(Eye + new Vec3(0f, 1f, 0f), atEye.Rotation);
        Assert.Equal(above, PoseSteps.FaceUser()(above, Frame));
        Assert.NotEqual(above.Rotation, PoseSteps.FaceUser(yawOnly: false)(above, Frame).Rotation);
    }

    [Fact]
    public void OrderMatters()
    {
        PoseStep atOne = PoseSteps.FixedDistance(1f), face = PoseSteps.FaceUser(yawOnly: false);
        PoseStep up = (goal, _) => new Pose3(goal.Position + new Vec3(0f, 0.5f, 0f), goal.Rotation);
        var start = new Pose3(new Vec3(0.5f, 1.6f, -1f));
        Pose3 distanceLast = up.Then(atOne)(start, Frame);
        Pose3 upLast = atOne.Then(up)(start, Frame);
        Assert.Equal(1f, distanceLast.Position.DistanceTo(Eye), 1e-4f);
        Assert.True(upLast.Position.DistanceTo(distanceLast.Position) > 0.1f);
        // A chain runs its list in the same order as Then.
        var chain = new SolverChain(new[] { atOne, up, face }, halfLifeMs: 0f);
        Pose3 expected = atOne.Then(up).Then(face)(start, Frame);
        Assert.Equal(expected, chain.Update(Frame, start));
    }

    [Fact]
    public void TheChainStartsFromTheHeadByDefault()
    {
        var chain = new SolverChain(new[] { PoseSteps.FixedDistance(1.2f), PoseSteps.FaceUser() }, halfLifeMs: 0f);
        var turned = new Pose3(Eye, Quat.AxisAngle(Vec3.Up, Rad(-30f)));
        Pose3 p = chain.Update(new SolverFrame(turned, 0L));
        Eq(Eye + turned.Forward * 1.2f, p.Position);
        Eq(-turned.Forward, p.Rotation.Rotate(Face));
    }

    [Fact]
    public void TheEndSmoothingHalvesTheGapEveryHalfLife()
    {
        var target = new Vec3(0f, 1.6f, -1f);
        var chain = new SolverChain(new PoseStep[] { (_, _) => new Pose3(target) }, halfLifeMs: 100f);
        Eq(target, chain.Update(new SolverFrame(Head, 0L)).Position);
        target = new Vec3(1f, 1.6f, -1f);
        Assert.Equal(0.5f, chain.Update(new SolverFrame(Head, 100L)).Position.X, 1e-3f);
        Assert.Equal(0.75f, chain.Update(new SolverFrame(Head, 200L)).Position.X, 1e-3f);
        Assert.Equal(0.75f, chain.Update(new SolverFrame(Head, 200L)).Position.X, 1e-4f);
        Assert.Equal(0.75f, chain.Update(new SolverFrame(Head, 150L)).Position.X, 1e-4f);
        chain.Reset();
        Assert.Equal(1f, chain.Update(new SolverFrame(Head, 300L)).Position.X, 1e-4f);
        chain.HalfLifeMs = 0f;
        target = new Vec3(-1f, 1.6f, -1f);
        Assert.Equal(-1f, chain.Update(new SolverFrame(Head, 316L)).Position.X, 1e-4f);
    }

    [Fact]
    public void TheEndSmoothingTurnsToo()
    {
        float yaw = 0f;
        var chain = new SolverChain(new PoseStep[] { (_, _) => new Pose3(new Vec3(0f, 1.6f, -1f), Quat.AxisAngle(Vec3.Up, Rad(yaw))) }, halfLifeMs: 100f);
        chain.Update(new SolverFrame(Head, 0L));
        yaw = 90f;
        Vec3 half = chain.Update(new SolverFrame(Head, 100L)).Rotation.Rotate(Vec3.Forward);
        Eq(Quat.AxisAngle(Vec3.Up, Rad(45f)).Rotate(Vec3.Forward), half);
    }

    [Fact]
    public void TheChainCopiesItsList()
    {
        var steps = new List<PoseStep> { PoseSteps.FixedDistance(1f) };
        var chain = new SolverChain(steps, halfLifeMs: 0f);
        steps.Add(PoseSteps.FixedDistance(2f));
        Assert.Equal(1f, chain.Update(Frame).Position.DistanceTo(Eye), 1e-4f);
    }
}
