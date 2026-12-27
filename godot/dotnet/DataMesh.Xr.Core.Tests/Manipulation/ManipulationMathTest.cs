// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers.Manipulation;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>Mirrors the Kotlin ManipulationMathTest and OrientedBoxTest.</summary>
public class ManipulationMathTest
{
    private static readonly ManipulationTransform Start = new(new Pose3(new Vec3(0f, 1.2f, -0.5f)), 1f);
    private static readonly Pose3 Grip0 = new(new Vec3(0.1f, 1.2f, -0.5f));

    [Fact]
    public void PinchPointIsBetweenTheTips()
    {
        M.Vec(new Vec3(0.2f, 1.3f, -0.4f), ManipulationMath.PinchPoint(M.Right(new Vec3(0.2f, 1.3f, -0.4f), true))!.Value);
        Assert.Null(ManipulationMath.PinchPoint(null));
        Assert.Null(ManipulationMath.Grip(M.Hand(HandSide.Right, Vec3.Zero, true, tracked: false)));
    }

    [Fact]
    public void NearGrabMovesWithTheHand()
    {
        var grip = new Pose3(Grip0.Position + new Vec3(0.1f, 0.05f, 0f));
        ManipulationTransform t = ManipulationMath.OneHandNear(Grip0, grip, Start);
        M.Vec(new Vec3(0.1f, 1.25f, -0.5f), t.Pose.Position);
        M.SameRotation(Quat.Identity, t.Pose.Rotation);
        Assert.Equal(1f, t.Scale);
    }

    [Fact]
    public void NearGrabTurnsAboutTheGrip()
    {
        Quat turn = Quat.AxisAngle(Vec3.Up, M.Deg(90f));
        ManipulationTransform t = ManipulationMath.OneHandNear(Grip0, new Pose3(Grip0.Position, turn), Start);
        // The object was 0.1 m left of the grip; turned 90 degrees left about +Y it is 0.1 m in front (+Z) of the grip.
        M.Vec(new Vec3(0.1f, 1.2f, -0.4f), t.Pose.Position);
        M.SameRotation(turn, t.Pose.Rotation);
    }

    [Fact]
    public void KeepUprightDropsTiltAndRoll()
    {
        Quat roll = Quat.AxisAngle(Vec3.Forward, M.Deg(40f));
        Quat yaw = Quat.AxisAngle(Vec3.Up, M.Deg(30f));
        ManipulationTransform t = ManipulationMath.OneHandNear(Grip0, new Pose3(Grip0.Position, yaw * roll), Start, new ManipulationConstraints(KeepUpright: true));
        M.SameRotation(yaw, t.Pose.Rotation);
        Assert.Equal(1.2f, t.Pose.Position.Y, 1e-4f);
    }

    [Fact]
    public void ConstraintsCanLockMoveAndRotate()
    {
        var grip = new Pose3(Grip0.Position + new Vec3(0.2f, 0f, 0f), Quat.AxisAngle(Vec3.Up, M.Deg(45f)));
        ManipulationTransform noMove = ManipulationMath.OneHandNear(Grip0, grip, Start, new ManipulationConstraints(AllowMove: false));
        M.Vec(Start.Pose.Position, noMove.Pose.Position);
        ManipulationTransform noTurn = ManipulationMath.OneHandNear(Grip0, grip, Start, new ManipulationConstraints(AllowRotate: false));
        M.SameRotation(Quat.Identity, noTurn.Pose.Rotation);
        M.Vec(new Vec3(0.2f, 1.2f, -0.5f), noTurn.Pose.Position);
    }

    [Fact]
    public void TwoHandsScaleAndMoveBetweenTheHands()
    {
        Vec3 a0 = new(-0.15f, 1.2f, -0.5f), b0 = new(0.15f, 1.2f, -0.5f);
        ManipulationTransform t = ManipulationMath.TwoHands(a0, b0, new Vec3(-0.3f, 1.3f, -0.5f), new Vec3(0.3f, 1.3f, -0.5f), Start);
        Assert.Equal(2f, t.Scale, 1e-4f);
        M.Vec(new Vec3(0f, 1.3f, -0.5f), t.Pose.Position);
        M.SameRotation(Quat.Identity, t.Pose.Rotation);
    }

    [Fact]
    public void TwoHandsScaleIsClamped()
    {
        Vec3 a0 = new(-0.1f, 1.2f, -0.5f), b0 = new(0.1f, 1.2f, -0.5f);
        var c = new ManipulationConstraints(MinScale: 0.5f, MaxScale: 1.5f);
        Assert.Equal(1.5f, ManipulationMath.TwoHands(a0, b0, a0 - new Vec3(0.5f, 0f, 0f), b0 + new Vec3(0.5f, 0f, 0f), Start, c).Scale, 1e-4f);
        Assert.Equal(0.5f, ManipulationMath.TwoHands(a0, b0, new Vec3(-0.01f, 1.2f, -0.5f), new Vec3(0.01f, 1.2f, -0.5f), Start, c).Scale, 1e-4f);
        Assert.Equal(1f, ManipulationMath.TwoHands(a0, b0, a0 * 2f, b0 * 2f, Start, new ManipulationConstraints(AllowScale: false)).Scale, 1e-4f);
    }

    [Fact]
    public void TwoHandsTurnWithTheLineBetweenThem()
    {
        Vec3 a0 = new(-0.1f, 1.2f, -0.5f), b0 = new(0.1f, 1.2f, -0.5f);
        // The right hand goes forward, the left back: a turn of 90 degrees to the left (about +Y) seen from above.
        ManipulationTransform t = ManipulationMath.TwoHands(a0, b0, new Vec3(0f, 1.2f, -0.4f), new Vec3(0f, 1.2f, -0.6f), Start);
        M.SameRotation(Quat.AxisAngle(Vec3.Up, M.Deg(90f)), t.Pose.Rotation);
        // Lifting one hand tilts the object, unless it is kept upright.
        ManipulationTransform tilt = ManipulationMath.TwoHands(a0, b0, a0, b0 + new Vec3(0f, 0.2f, 0f), Start, new ManipulationConstraints(KeepUpright: true));
        M.SameRotation(Quat.Identity, tilt.Pose.Rotation);
    }

    [Fact]
    public void WithoutMoveTwoHandsTurnAndScaleAboutTheCentre()
    {
        Vec3 a0 = new(0.1f, 1.2f, -0.5f), b0 = new(0.3f, 1.2f, -0.5f);
        ManipulationTransform t = ManipulationMath.TwoHands(a0, b0, new Vec3(0f, 1.2f, -0.5f), new Vec3(0.4f, 1.2f, -0.5f), Start, new ManipulationConstraints(AllowMove: false));
        M.Vec(Start.Pose.Position, t.Pose.Position);
        Assert.Equal(2f, t.Scale, 1e-4f);
    }

    [Fact]
    public void FarGrabKeepsThePointOnTheRay()
    {
        Ray3 ray0 = Ray3.Of(new Vec3(0.2f, 1.3f, -0.2f), new Vec3(0f, 0f, -1f));
        var obj = new ManipulationTransform(new Pose3(new Vec3(0.2f, 1.3f, -1.5f)), 1f);
        Ray3 swung = Ray3.Of(ray0.Origin, new Vec3(-1f, 0f, -1f));
        ManipulationTransform t = ManipulationMath.OneHandFar(ray0, 1.2f, swung, 1.2f, obj);
        // The object's centre was 0.1 m beyond the hit point along the old ray; it keeps that offset (world).
        M.Vec(swung.At(1.2f) + new Vec3(0f, 0f, -0.1f), t.Pose.Position);
        M.SameRotation(Quat.Identity, t.Pose.Rotation);
        Assert.Equal(obj, ManipulationMath.OneHandFar(ray0, 1.2f, swung, 1.2f, obj, new ManipulationConstraints(AllowMove: false)));
    }

    [Fact]
    public void FarDistanceFollowsTheHandsReach()
    {
        Vec3 eye = new(0f, 1.6f, 0f), hand0 = new(0f, 1.6f, -0.4f);
        Assert.Equal(1.2f, ManipulationMath.FarDistance(1f, eye, hand0, new Vec3(0f, 1.6f, -0.5f), 2f, 0.2f), 1e-4f);
        Assert.Equal(0.8f, ManipulationMath.FarDistance(1f, eye, hand0, new Vec3(0f, 1.6f, -0.3f), 2f, 0.2f), 1e-4f);
        Assert.Equal(0.2f, ManipulationMath.FarDistance(0.3f, eye, hand0, new Vec3(0f, 1.6f, -0.1f), 2f, 0.2f), 1e-4f);
    }

    [Fact]
    public void FromToAndYawOnly()
    {
        M.Vec(new Vec3(0f, 0f, 1f), ManipulationMath.FromTo(Vec3.Forward, new Vec3(0f, 0f, 1f)).Rotate(Vec3.Forward));
        M.Vec(Vec3.Up, ManipulationMath.FromTo(Vec3.Right, Vec3.Up).Rotate(Vec3.Right));
        M.SameRotation(Quat.Identity, ManipulationMath.FromTo(Vec3.Zero, Vec3.Up));
        Quat yaw = Quat.AxisAngle(Vec3.Up, M.Deg(-70f));
        M.SameRotation(yaw, ManipulationMath.YawOnly(yaw * Quat.AxisAngle(Vec3.Right, M.Deg(30f))));
        // Pitched straight down: the heading comes from the right axis.
        M.SameRotation(yaw, ManipulationMath.YawOnly(yaw * Quat.AxisAngle(Vec3.Right, M.Deg(-90f))));
    }

    [Fact]
    public void DefaultTransformIsTheIdentityAtScaleOne()
    {
        var t = new ManipulationTransform();
        Assert.Equal(Pose3.Identity, t.Pose);
        Assert.Equal(1f, t.Scale);
    }

    // ---- OrientedBox (the Kotlin OrientedBoxTest) ----

    private static readonly OrientedBox Box = new(new Pose3(new Vec3(0f, 1f, -2f)), new Vec3(0.5f, 0.25f, 0.1f));

    [Fact]
    public void CornersFollowTheBitOrder()
    {
        M.Vec(new Vec3(-0.5f, 0.75f, -2.1f), Box.Corners[0]);
        M.Vec(new Vec3(0.5f, 1.25f, -1.9f), Box.Corners[7]);
        M.Vec(new Vec3(0.5f, 0.75f, -2.1f), Box.Corners[1]);
    }

    [Fact]
    public void DistanceIsZeroInside()
    {
        Assert.True(Box.Contains(new Vec3(0.4f, 1.2f, -2f)));
        Assert.Equal(0.3f, Box.DistanceTo(new Vec3(0.8f, 1f, -2f)), 1e-4f);
        Assert.False(Box.Contains(new Vec3(0f, 1f, -1.8f)));
    }

    [Fact]
    public void RayHitsTheNearFace()
    {
        Assert.Equal(1.9f, Box.Intersect(Ray3.Of(new Vec3(0f, 1f, 0f), Vec3.Forward))!.Value, 1e-4f);
        Assert.Null(Box.Intersect(Ray3.Of(new Vec3(0f, 1f, 0f), new Vec3(0f, 0f, 1f))));
        Assert.Null(Box.Intersect(Ray3.Of(new Vec3(0f, 2f, 0f), Vec3.Forward)));
        Assert.Equal(0f, Box.Intersect(Ray3.Of(new Vec3(0f, 1f, -2f), Vec3.Forward))!.Value, 1e-6f);
    }

    [Fact]
    public void RotatedBoxAndScaledTransform()
    {
        var turned = new OrientedBox(new Pose3(new Vec3(0f, 1f, -2f), Quat.AxisAngle(Vec3.Up, M.Deg(90f))), new Vec3(0.5f, 0.25f, 0.1f));
        // Turned 90 degrees, its long side runs along z: the ray meets it 0.5 m before the centre.
        Assert.Equal(1.5f, turned.Intersect(Ray3.Of(new Vec3(0f, 1f, 0f), Vec3.Forward))!.Value, 1e-4f);
        OrientedBox scaled = OrientedBox.Of(new ManipulationTransform(Pose3.Identity, 2f), new Vec3(0.1f, 0.1f, 0.1f));
        M.Vec(new Vec3(0.2f, 0.2f, 0.2f), scaled.HalfExtents);
    }
}
