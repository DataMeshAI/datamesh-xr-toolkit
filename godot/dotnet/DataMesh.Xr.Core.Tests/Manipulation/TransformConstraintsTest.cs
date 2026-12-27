// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers.Manipulation;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>Mirrors the Kotlin TransformConstraintsTest: each built-in constraint as a pure function of the start, the proposed transform and the eye.</summary>
public class TransformConstraintsTest
{
    private static readonly Pose3 Eye = new(new Vec3(0f, 1.6f, 0f));
    private static readonly ConstraintContext Near = new(Eye, ManipulationPhase.Near);
    private static readonly ManipulationTransform Start = new(new Pose3(new Vec3(0.1f, 1.3f, -0.5f), Quat.AxisAngle(Vec3.Up, M.Deg(-20f))), 1.5f);

    private static ManipulationTransform Run(TransformConstraint c, ManipulationTransform proposed, ConstraintContext? context = null)
    {
        c.Start(Start, Near);
        return c.Apply(proposed, context ?? Near);
    }

    private static ManipulationTransform Moved(Vec3 by, Quat? turn = null, float scale = 1.5f) =>
        new(new Pose3(Start.Pose.Position + by, (turn ?? Quat.Identity) * Start.Pose.Rotation), scale);

    [Fact]
    public void MoveAxesKeepsLockedWorldAxesAtTheirStartValues()
    {
        Quat turn = Quat.AxisAngle(Vec3.Right, M.Deg(30f));
        ManipulationTransform o = Run(TransformConstraints.MoveAxes(true, false, true), Moved(new Vec3(0.2f, 0.15f, -0.1f), turn, 2f));
        M.Vec(new Vec3(0.3f, 1.3f, -0.6f), o.Pose.Position);
        M.SameRotation(turn * Start.Pose.Rotation, o.Pose.Rotation);
        Assert.Equal(2f, o.Scale);
    }

    [Fact]
    public void MoveAxesInLocalSpaceUsesTheObjectsAxesAtTheStart()
    {
        // Only along the object's own x axis (turned -20 degrees about +Y at the start).
        TransformConstraint c = TransformConstraints.MoveAxes(true, false, false, ConstraintSpace.Local);
        Vec3 axis = Start.Pose.Right;
        ManipulationTransform o = Run(c, Moved(axis * 0.2f + new Vec3(0f, 0.1f, 0f) + axis.Cross(Vec3.Up) * 0.05f));
        M.Vec(Start.Pose.Position + axis * 0.2f, o.Pose.Position);
    }

    [Fact]
    public void MoveAxesWithEveryAxisAllowedReturnsTheProposedTransform()
    {
        ManipulationTransform p = Moved(new Vec3(0.1f, 0.1f, 0.1f));
        Assert.Equal(p, Run(TransformConstraints.MoveAxes(true, true, true), p));
    }

    [Fact]
    public void RotationAxesYOnlyMatchesKeepUpright()
    {
        var upright = new ManipulationConstraints(KeepUpright: true);
        Quat[] turns =
        {
            Quat.AxisAngle(Vec3.Up, M.Deg(40f)),
            Quat.AxisAngle(Vec3.Up, M.Deg(-70f)) * Quat.AxisAngle(Vec3.Right, M.Deg(25f)),
            Quat.AxisAngle(new Vec3(1f, 2f, 0.5f), M.Deg(60f)),
            Quat.AxisAngle(Vec3.Right, M.Deg(89.5f)), // forward nearly vertical: both fall back to the right axis
        };
        foreach (Quat turn in turns)
        {
            ManipulationTransform o = Run(TransformConstraints.RotationAxes(false, true, false), Moved(Vec3.Zero, turn));
            M.SameRotation(ManipulationMath.Constrain(turn, upright) * Start.Pose.Rotation, o.Pose.Rotation, 1e-4f);
        }
    }

    [Fact]
    public void RotationAxesKeepsOnlyTheAllowedAxis()
    {
        float pitch = M.Deg(30f);
        Quat turn = Quat.AxisAngle(Vec3.Right, pitch) * Quat.AxisAngle(Vec3.Up, M.Deg(50f));
        M.SameRotation(Start.Pose.Rotation, Run(TransformConstraints.RotationAxes(false, false, false), Moved(Vec3.Zero, turn)).Pose.Rotation);
        // About x alone: a pure pitch passes through unchanged; a pure yaw is removed.
        Quat XOnly(Quat q) => Run(TransformConstraints.RotationAxes(true, false, false), Moved(Vec3.Zero, q)).Pose.Rotation;
        M.SameRotation(Quat.AxisAngle(Vec3.Right, pitch) * Start.Pose.Rotation, XOnly(Quat.AxisAngle(Vec3.Right, pitch)));
        M.SameRotation(Start.Pose.Rotation, XOnly(Quat.AxisAngle(Vec3.Up, M.Deg(50f))));
        // Roll alone.
        ManipulationTransform zOnly = Run(TransformConstraints.RotationAxes(false, false, true), Moved(Vec3.Zero, Quat.AxisAngle(Vec3.Forward, M.Deg(35f))));
        M.SameRotation(Quat.AxisAngle(Vec3.Forward, M.Deg(35f)) * Start.Pose.Rotation, zOnly.Pose.Rotation);
    }

    [Fact]
    public void RotationAxesWithTwoAllowedRemovesTheTwistAboutTheLockedOne()
    {
        // No yaw: a pure yaw disappears, a pure pitch or roll stays.
        Quat C(Quat q) => Run(TransformConstraints.RotationAxes(true, false, true), Moved(Vec3.Zero, q)).Pose.Rotation;
        M.SameRotation(Start.Pose.Rotation, C(Quat.AxisAngle(Vec3.Up, M.Deg(45f))));
        M.SameRotation(Quat.AxisAngle(Vec3.Right, M.Deg(30f)) * Start.Pose.Rotation, C(Quat.AxisAngle(Vec3.Right, M.Deg(30f))));
        M.SameRotation(Quat.AxisAngle(Vec3.Forward, M.Deg(20f)) * Start.Pose.Rotation, C(Quat.AxisAngle(Vec3.Forward, M.Deg(20f))));
        // A mix: the result has no twist about +Y left.
        Quat o = C(Quat.AxisAngle(Vec3.Up, M.Deg(60f)) * Quat.AxisAngle(Vec3.Right, M.Deg(20f)));
        Quat turn = o * Start.Pose.Rotation.Inverse();
        Assert.Equal(0f, ConstraintMath.Twist(turn, Vec3.Up).Y, 1e-4f);
    }

    [Fact]
    public void FaceUserTurnsTheFaceTowardTheEye()
    {
        Vec3 at = new(0.4f, 1.2f, -0.6f);
        var p = new ManipulationTransform(new Pose3(at, Quat.AxisAngle(Vec3.Right, M.Deg(40f))), 1f);
        ManipulationTransform upright = Run(TransformConstraints.FaceUser(), p);
        Vec3 face = upright.Pose.Rotation.Rotate(new Vec3(0f, 0f, 1f));
        Vec3 toEye = new Vec3(Eye.Position.X - at.X, 0f, Eye.Position.Z - at.Z).Normalized();
        M.Vec(toEye, face);
        M.Vec(Vec3.Up, upright.Pose.Rotation.Rotate(Vec3.Up));
        M.Vec(at, upright.Pose.Position);
        ManipulationTransform full = Run(TransformConstraints.FaceUser(yawOnly: false), p);
        M.Vec((Eye.Position - at).Normalized(), full.Pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)));
        ManipulationTransform back = Run(TransformConstraints.FaceUser(back: true), p);
        M.Vec(-toEye, back.Pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)));
    }

    [Fact]
    public void FaceUserAtTheEyeKeepsTheRotation()
    {
        var p = new ManipulationTransform(new Pose3(Eye.Position, Quat.AxisAngle(Vec3.Up, M.Deg(10f))), 1f);
        Assert.Equal(p, Run(TransformConstraints.FaceUser(), p));
    }

    [Fact]
    public void FixedDistanceHoldsAfterTheHeadMoves()
    {
        TransformConstraint c = TransformConstraints.FixedDistance();
        float d0 = Start.Pose.Position.DistanceTo(Eye.Position);
        c.Start(Start, Near);
        var walked = new Pose3(new Vec3(0.3f, 1.6f, 0.4f), Quat.AxisAngle(Vec3.Up, M.Deg(30f)));
        ManipulationTransform proposed = Moved(new Vec3(0.2f, 0.1f, -0.3f));
        ManipulationTransform o = c.Apply(proposed, new ConstraintContext(walked, ManipulationPhase.Near));
        Assert.Equal(d0, o.Pose.Position.DistanceTo(walked.Position), 1e-4f);
        // Along the line from the eye through the proposed position.
        Vec3 dir = (proposed.Pose.Position - walked.Position).Normalized();
        M.Vec(walked.Position + dir * d0, o.Pose.Position);
        M.SameRotation(proposed.Pose.Rotation, o.Pose.Rotation);
        // At the eye: placed straight ahead.
        ManipulationTransform atEye = c.Apply(new ManipulationTransform(new Pose3(walked.Position), 1f), new ConstraintContext(walked, ManipulationPhase.Near));
        M.Vec(walked.Position + walked.Forward * d0, atEye.Pose.Position);
    }

    [Fact]
    public void FixedRotationToUserTurnsWithTheHead()
    {
        TransformConstraint c = TransformConstraints.FixedRotationToUser();
        c.Start(Start, Near);
        var turned = new Pose3(Eye.Position, Quat.AxisAngle(Vec3.Up, M.Deg(45f)));
        ManipulationTransform o = c.Apply(Moved(new Vec3(0.1f, 0f, 0f), Quat.AxisAngle(Vec3.Right, M.Deg(30f))), new ConstraintContext(turned, ManipulationPhase.Far));
        M.SameRotation(Quat.AxisAngle(Vec3.Up, M.Deg(45f)) * Start.Pose.Rotation, o.Pose.Rotation);
        M.Vec(Start.Pose.Position + new Vec3(0.1f, 0f, 0f), o.Pose.Position);
    }

    [Fact]
    public void FixedRotationToWorldKeepsTheStartRotation()
    {
        ManipulationTransform o = Run(TransformConstraints.FixedRotationToWorld(), Moved(new Vec3(0f, 0.1f, 0f), Quat.AxisAngle(Vec3.Up, M.Deg(90f)), 2f));
        M.SameRotation(Start.Pose.Rotation, o.Pose.Rotation);
        Assert.Equal(2f, o.Scale);
    }

    [Fact]
    public void WithoutStartTheFirstTransformIsTheStart()
    {
        TransformConstraint c = TransformConstraints.FixedRotationToWorld();
        M.SameRotation(Start.Pose.Rotation, c.Apply(Start, Near).Pose.Rotation);
        M.SameRotation(Start.Pose.Rotation, c.Apply(Moved(Vec3.Zero, Quat.AxisAngle(Vec3.Up, M.Deg(90f))), Near).Pose.Rotation);
    }

    [Fact]
    public void OnlyInAppliesInItsPhasesAndAlwaysStarts()
    {
        TransformConstraint c = TransformConstraints.OnlyIn(new HashSet<ManipulationPhase> { ManipulationPhase.TwoHanded }, TransformConstraints.FixedRotationToWorld());
        c.Start(Start, Near);
        ManipulationTransform turned = Moved(Vec3.Zero, Quat.AxisAngle(Vec3.Up, M.Deg(60f)));
        Assert.Equal(turned, c.Apply(turned, Near));
        M.SameRotation(Start.Pose.Rotation, c.Apply(turned, new ConstraintContext(Eye, ManipulationPhase.TwoHanded)).Pose.Rotation);
    }

    [Fact]
    public void LaterConstraintsOverrideEarlierOnes()
    {
        var list = new List<TransformConstraint> { TransformConstraints.FaceUser(), TransformConstraints.FixedRotationToWorld() };
        foreach (TransformConstraint c in list) c.Start(Start, Near);
        M.SameRotation(Start.Pose.Rotation, ManipulationMath.ApplyConstraints(Moved(new Vec3(0.2f, 0f, 0f)), list, Near).Pose.Rotation);
        ManipulationTransform faced = ManipulationMath.ApplyConstraints(Moved(new Vec3(0.2f, 0f, 0f)), Enumerable.Reverse(list).ToList(), Near);
        Assert.True(faced.Pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)).X < 0f); // right of the eye, so the face points left
    }

    [Fact]
    public void ApplyConstraintsWithAnEmptyListReturnsTheSameTransform()
    {
        ManipulationTransform p = Moved(new Vec3(0.1f, 0f, 0f));
        Assert.Equal(p, ManipulationMath.ApplyConstraints(p, new List<TransformConstraint>(), Near));
    }
}
