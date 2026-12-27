// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin HandConstraintSolverTest.</summary>
public class HandConstraintSolverTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);
    // Palms in front of the user, palm facing the eye (the joint's -Y points at the eye), fingers up.
    private static readonly Pose3 LeftPalm = PalmFacing(new Vec3(-0.12f, 1.3f, -0.4f));
    private static readonly Pose3 RightPalm = PalmFacing(new Vec3(0.12f, 1.3f, -0.4f));

    private static Pose3 PalmFacing(Vec3 at)
    {
        Vec3 towardEye = (Eye - at).Normalized();
        Vec3 y = -towardEye;
        Vec3 z = -(Vec3.Up - y * Vec3.Up.Dot(y)).Normalized();
        Vec3 x = y.Cross(z).Normalized();
        return new Pose3(at, Quat.FromAxes(x, y, z));
    }

    private static float Dot(Quat a, Quat b) => a.X * b.X + a.Y * b.Y + a.Z * b.Z + a.W * b.W;

    [Fact]
    public void LeftHandMenuGoesToTheUsersRight() =>
        Assert.True(HandConstraintSolver.Solve(LeftPalm, HandSide.Left, Eye, 0.2f, 0.15f).Position.X > LeftPalm.Position.X + 0.1f);

    [Fact]
    public void RightHandMenuGoesToTheUsersLeft() =>
        Assert.True(HandConstraintSolver.Solve(RightPalm, HandSide.Right, Eye, 0.2f, 0.15f).Position.X < RightPalm.Position.X - 0.1f);

    [Fact]
    public void OffsetIsPalmEdgePlusGapPlusHalfTheMenu()
    {
        Pose3 p = HandConstraintSolver.Solve(LeftPalm, HandSide.Left, Eye, 0.2f, 0.15f, new HandConstraintConfig(0.04f, 0.03f, 0.02f));
        Vec3 d = p.Position - LeftPalm.Position;
        Assert.Equal(0.02f, d.Y, 1e-4f);
        var horizontal = new Vec3(d.X, 0f, d.Z);
        Assert.Equal(0.04f + 0.03f + 0.1f, horizontal.Length, 1e-4f);
        Vec3 s = LeftPalm.Position - Eye;
        Assert.Equal(0f, horizontal.Dot(new Vec3(s.X, 0f, s.Z).Normalized()), 1e-4f);
    }

    [Fact]
    public void PanelFacesTheEyeWithoutRoll()
    {
        foreach ((Pose3 palm, HandSide side) in new[] { (LeftPalm, HandSide.Left), (RightPalm, HandSide.Right) })
        {
            Pose3 p = HandConstraintSolver.Solve(palm, side, Eye, 0.2f, 0.15f);
            Vec3 face = p.Rotation.Rotate(new Vec3(0f, 0f, 1f));
            Assert.True(face.Dot((Eye - p.Position).Normalized()) > 0.9999f);
            Assert.True(MathF.Abs(p.Right.Y) < 1e-4f, "right is level");
            Assert.True(p.Up.Y > 0f);
        }
    }

    [Fact]
    public void WristRollDoesNotMoveOrTurnTheMenu()
    {
        var rolled = new Pose3(LeftPalm.Position, LeftPalm.Rotation * Quat.AxisAngle(new Vec3(0f, 0f, 1f), 0.6f));
        Pose3 a = HandConstraintSolver.Solve(LeftPalm, HandSide.Left, Eye, 0.2f, 0.15f);
        Pose3 b = HandConstraintSolver.Solve(rolled, HandSide.Left, Eye, 0.2f, 0.15f);
        Assert.True(a.Position.DistanceTo(b.Position) < 1e-5f);
        Assert.True(MathF.Abs(Dot(a.Rotation, b.Rotation)) > 0.99999f);
    }

    [Fact]
    public void PalmStraightBelowTheEyeStillGivesAPose()
    {
        Pose3 p = HandConstraintSolver.Solve(new Pose3(new Vec3(0f, 1.0f, 0f)), HandSide.Left, Eye, 0.2f, 0.15f);
        Assert.True(p.Position.X > 0f);
        Assert.False(float.IsNaN(p.Position.X) || float.IsNaN(p.Rotation.W));
    }

    [Fact]
    public void SmoothStartsAtTheTargetAndConverges()
    {
        var target = new Pose3(new Vec3(1f, 0f, 0f), Quat.AxisAngle(Vec3.Up, 1f));
        Assert.Equal(target, HandConstraintSolver.Smooth(null, target, 16));
        var start = new Pose3(Vec3.Zero, Quat.Identity);
        Assert.Equal(0.5f, HandConstraintSolver.Smooth(start, target, 60, halfLifeMs: 60).Position.X, 1e-4f);
        Pose3 p = start;
        for (int i = 0; i < 60; i++) p = HandConstraintSolver.Smooth(p, target, 16);
        Assert.True(p.Position.DistanceTo(target.Position) < 1e-3f);
        Assert.True(MathF.Abs(Dot(p.Rotation, target.Rotation)) > 0.99999f);
    }

    [Fact]
    public void SmoothTakesTheShortArcForANegatedQuaternion()
    {
        Quat q = Quat.AxisAngle(Vec3.Up, 0.5f);
        Quat r = HandConstraintSolver.Nlerp(q, new Quat(-q.X, -q.Y, -q.Z, -q.W), 0.5f);
        Assert.True(MathF.Abs(Dot(r, q)) > 0.99999f);
        Assert.True(r.Rotate(Vec3.Right).DistanceTo(q.Rotate(Vec3.Right)) < 1e-5f);
    }

    [Fact]
    public void SmoothWithNoElapsedTimeKeepsThePrevious()
    {
        var prev = new Pose3(new Vec3(1f, 2f, 3f));
        Assert.Equal(prev, HandConstraintSolver.Smooth(prev, new Pose3(), 0));
    }
}
