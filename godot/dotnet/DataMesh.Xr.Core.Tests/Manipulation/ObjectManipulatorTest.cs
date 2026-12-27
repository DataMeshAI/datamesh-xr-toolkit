// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers.Manipulation;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>Mirrors the Kotlin ObjectManipulatorTest and ObjectManipulatorConstraintsTest: the grab rules over hand frames, on a virtual clock.</summary>
public class ObjectManipulatorTest
{
    private static readonly Vec3 Centre = new(0.1f, 1.3f, -0.45f);
    private static readonly Vec3 Half = new(0.05f, 0.05f, 0.05f);
    private long now;

    private static ObjectManipulator Manipulator(Vec3? centre = null) => new(new ManipulationTransform(new Pose3(centre ?? Centre)), Half);

    private ManipulationState Feed(ObjectManipulator m, HandFrame? left = null, HandFrame? right = null, Pose3? head = null, long stepMs = 100)
    {
        now += stepMs;
        return m.Update(new HandsFrame(left, right, head ?? M.Head, now));
    }

    [Fact]
    public void NearPinchGrabsMovesAndLetsGo()
    {
        ObjectManipulator m = Manipulator();
        Vec3 side = Centre + new Vec3(0.06f, 0f, 0f);
        Assert.Equal(new[] { HandSide.Right }, Feed(m, right: M.Right(side, false)).Hovered);
        ManipulationState grabbed = Feed(m, right: M.Right(side, true));
        Assert.Equal(ManipulationPhase.Near, grabbed.Phase);
        Assert.True(grabbed.Started);
        ManipulationState moved = Feed(m, right: M.Right(side + new Vec3(0.1f, 0.05f, 0f), true));
        M.Vec(Centre + new Vec3(0.1f, 0.05f, 0f), moved.Transform.Pose.Position);
        ManipulationState released = Feed(m, right: M.Right(side + new Vec3(0.1f, 0.05f, 0f), false));
        Assert.Equal(ManipulationPhase.Idle, released.Phase);
        Assert.True(released.Ended);
        Feed(m, right: M.Right(side + new Vec3(0.3f, 0f, 0f), false));
        M.Vec(Centre + new Vec3(0.1f, 0.05f, 0f), m.Transform.Pose.Position);
    }

    [Fact]
    public void APinchStartedElsewhereNeverGrabs()
    {
        ObjectManipulator m = Manipulator();
        Vec3 away = Centre + new Vec3(0.3f, 0f, 0.2f);
        Feed(m, right: M.Right(away, false));
        Feed(m, right: M.Right(away, true));
        Assert.Equal(ManipulationPhase.Idle, Feed(m, right: M.Right(Centre + new Vec3(0.06f, 0f, 0f), true)).Phase);
        Feed(m, right: M.Right(Centre + new Vec3(0.2f, 0f, 0f), true));
        M.Vec(Centre, m.Transform.Pose.Position);
    }

    [Fact]
    public void FarPinchSlidesAlongTheRayAndPullsIn()
    {
        Vec3 handAt = new(0.2f, 1.3f, -0.3f);
        Ray3 ray = HandRay.Compute(M.Right(handAt, false), M.Head)!.Value;
        Vec3 target = ray.At(1.5f);
        var m = new ObjectManipulator(new ManipulationTransform(new Pose3(target)), new Vec3(0.1f, 0.1f, 0.1f));
        ManipulationState hover = Feed(m, right: M.Right(handAt, false));
        Assert.Contains(HandSide.Right, hover.Hovered);
        Assert.True(hover.RayHits.ContainsKey(HandSide.Right));
        Assert.Equal(ManipulationPhase.Far, Feed(m, right: M.Right(handAt, true)).Phase);
        // Pulling the hand 5 cm toward the eye brings the object nearer (2x gain by default).
        Vec3 eye = M.Head.Position;
        Vec3 pulled = handAt + (eye - handAt).Normalized() * 0.05f;
        ManipulationState s = Feed(m, right: M.Right(pulled, true));
        Assert.Equal(ManipulationPhase.Far, s.Phase);
        Assert.True(s.Transform.Pose.Position.DistanceTo(eye) < target.DistanceTo(eye) - 0.05f);
    }

    [Fact]
    public void FarGrabCanBeSwitchedOff()
    {
        Vec3 handAt = new(0.2f, 1.3f, -0.3f);
        Ray3 ray = HandRay.Compute(M.Right(handAt, false), M.Head)!.Value;
        var m = new ObjectManipulator(new ManipulationTransform(new Pose3(ray.At(1.5f))), new Vec3(0.1f, 0.1f, 0.1f), new ObjectManipulatorConfig(FarGrab: false));
        Feed(m, right: M.Right(handAt, false));
        Assert.Equal(ManipulationPhase.Idle, Feed(m, right: M.Right(handAt, true)).Phase);
    }

    [Fact]
    public void TwoHandsScaleAndOneHandCarriesOn()
    {
        ObjectManipulator m = Manipulator();
        Vec3 l0 = Centre - new Vec3(0.06f, 0f, 0f), r0 = Centre + new Vec3(0.06f, 0f, 0f);
        Feed(m, M.Left(l0, false), M.Right(r0, false));
        Assert.Equal(ManipulationPhase.Near, Feed(m, M.Left(l0, false), M.Right(r0, true)).Phase);
        Assert.Equal(ManipulationPhase.TwoHanded, Feed(m, M.Left(l0, true), M.Right(r0, true)).Phase);
        Vec3 l1 = Centre - new Vec3(0.12f, 0f, 0f), r1 = Centre + new Vec3(0.12f, 0f, 0f);
        ManipulationState spread = Feed(m, M.Left(l1, true), M.Right(r1, true));
        Assert.Equal(2f, spread.Transform.Scale, 1e-3f);
        M.Vec(Centre, spread.Transform.Pose.Position);
        // The left hand lets go: the right carries on from where the object is, without a jump.
        ManipulationState one = Feed(m, M.Left(l1, false), M.Right(r1, true));
        Assert.Equal(ManipulationPhase.Near, one.Phase);
        M.Vec(Centre, one.Transform.Pose.Position);
        Assert.Equal(2f, Feed(m, M.Left(l1, false), M.Right(r1 + new Vec3(0f, 0.1f, 0f), true)).Transform.Scale, 1e-3f);
        M.Vec(Centre + new Vec3(0f, 0.1f, 0f), m.Transform.Pose.Position);
    }

    [Fact]
    public void LosingTheHandLetsGo()
    {
        ObjectManipulator m = Manipulator();
        Vec3 side = Centre + new Vec3(0.06f, 0f, 0f);
        Feed(m, right: M.Right(side, false));
        Feed(m, right: M.Right(side, true));
        ManipulationState lost = Feed(m, right: M.Hand(HandSide.Right, side, true, tracked: false));
        Assert.Equal(ManipulationPhase.Idle, lost.Phase);
        Assert.True(lost.Ended);
    }

    [Fact]
    public void VisibleHandlesAreDraggedInsteadOfTheObject()
    {
        ObjectManipulator m = Manipulator();
        var bounds = new BoundsControl();
        m.Bounds = bounds;
        Vec3 corner = m.Box.Corners[7];
        // Hidden handles: a pinch at the corner grabs the object.
        Feed(m, right: M.Right(corner, false));
        Assert.Equal(ManipulationPhase.Near, Feed(m, right: M.Right(corner, true)).Phase);
        Feed(m, right: M.Right(corner, false));
        bounds.Visible = true;
        Assert.Equal(7, Feed(m, right: M.Right(corner, false)).HoveredHandle?.Index);
        ManipulationState s = Feed(m, right: M.Right(corner, true));
        Assert.Equal(ManipulationPhase.Handle, s.Phase);
        Assert.Equal(7, s.Handle?.Index);
        // The other hand cannot grab the object during a handle drag.
        Vec3 other = Centre - new Vec3(0.06f, 0f, 0f);
        Feed(m, M.Left(other, false), M.Right(corner, true));
        Feed(m, M.Left(other, true), M.Right(corner, true));
        ManipulationState scaled = Feed(m, M.Left(other, true), M.Right(Centre + (corner - Centre) * 1.5f, true));
        Assert.Equal(ManipulationPhase.Handle, scaled.Phase);
        Assert.Equal(1.5f, scaled.Transform.Scale, 1e-3f);
        M.Vec(Centre, scaled.Transform.Pose.Position);
        ManipulationState done = Feed(m, M.Left(other, false), M.Right(corner, false));
        Assert.Equal(ManipulationPhase.Idle, done.Phase);
        Assert.Null(bounds.Active);
    }

    [Fact]
    public void SettingTheTransformMovesTheObject()
    {
        ObjectManipulator m = Manipulator();
        m.Transform = new ManipulationTransform(new Pose3(new Vec3(1f, 1f, -1f)), 1.5f);
        ManipulationState s = Feed(m);
        M.Vec(new Vec3(1f, 1f, -1f), s.Bounds.Centre);
        M.Vec(Half * 1.5f, s.Bounds.HalfExtents);
        Assert.False(s.Started);
    }

    [Fact]
    public void ReleaseLetsGoMidGrab()
    {
        ObjectManipulator m = Manipulator();
        Vec3 side = Centre + new Vec3(0.06f, 0f, 0f);
        Feed(m, right: M.Right(side, false));
        Assert.Equal(ManipulationPhase.Near, Feed(m, right: M.Right(side, true)).Phase);
        m.Release();
        // Still pinching: a held pinch does not grab again.
        Assert.Equal(ManipulationPhase.Idle, Feed(m, right: M.Right(side + new Vec3(0.05f, 0f, 0f), true)).Phase);
        M.Vec(Centre, m.Transform.Pose.Position);
    }

    // ---- Transform constraints (the Kotlin ObjectManipulatorConstraintsTest, with the minimal test hand) ----

    /// <summary>Records what the manipulator calls.</summary>
    private sealed class Spy : TransformConstraint
    {
        public readonly List<(ManipulationPhase Phase, ManipulationTransform Start)> Starts = new();
        public readonly List<ManipulationPhase> Phases = new();

        public override void Start(ManipulationTransform start, ConstraintContext context) => Starts.Add((context.Phase, start));

        public override ManipulationTransform Apply(ManipulationTransform proposed, ConstraintContext context)
        {
            Phases.Add(context.Phase);
            return proposed;
        }
    }

    private static readonly Vec3 CCentre = new(0f, 1.3f, -0.45f);
    private static readonly Vec3 RightGrip = CCentre + new Vec3(0.06f, 0f, 0f);
    private static readonly Vec3 LeftGrip = CCentre - new Vec3(0.06f, 0f, 0f);

    [Fact]
    public void MoveAxesHoldsTheHeightThroughANearGrab()
    {
        ObjectManipulator m = Manipulator(CCentre);
        m.TransformConstraints = new[] { TransformConstraints.MoveAxes(true, false, true) };
        Feed(m, right: M.Right(RightGrip, false), stepMs: 50);
        Assert.Equal(ManipulationPhase.Near, Feed(m, right: M.Right(RightGrip, true), stepMs: 50).Phase);
        ManipulationState s = Feed(m, right: M.Right(RightGrip + new Vec3(0.1f, 0.08f, -0.05f), true), stepMs: 50);
        Assert.Equal(ManipulationPhase.Near, s.Phase);
        M.Vec(CCentre + new Vec3(0.1f, 0f, -0.05f), s.Transform.Pose.Position, 5e-3f);
    }

    [Fact]
    public void NoConstraintsIsTodaysBehaviour()
    {
        ObjectManipulator plain = Manipulator(CCentre);
        ObjectManipulator empty = Manipulator(CCentre);
        empty.TransformConstraints = new List<TransformConstraint>();
        Vec3[] path = { RightGrip, RightGrip, RightGrip + new Vec3(0.05f, 0.04f, 0f), RightGrip + new Vec3(0.1f, 0.08f, -0.05f) };
        for (int i = 0; i < path.Length; i++)
        {
            ManipulationState a = Feed(plain, right: M.Right(path[i], i > 0), stepMs: 50);
            now -= 50;
            ManipulationState b = Feed(empty, right: M.Right(path[i], i > 0), stepMs: 50);
            Assert.Equal(a.Phase, b.Phase);
            Assert.Equal(a.Transform, b.Transform);
            Assert.Equal(a.Bounds, b.Bounds);
            Assert.Equal(a.Grabbing, b.Grabbing);
            Assert.Equal(a.Hovered, b.Hovered);
            Assert.Equal(a.Rays, b.Rays);
            Assert.Equal(a.RayHits, b.RayHits);
            Assert.Equal((a.Handle, a.HoveredHandle, a.Started, a.Ended), (b.Handle, b.HoveredHandle, b.Started, b.Ended));
        }
    }

    [Fact]
    public void StartRunsOnEachGrabChangeAndApplyInEveryHeldPhase()
    {
        var spy = new Spy();
        ObjectManipulator m = Manipulator(CCentre);
        m.TransformConstraints = new[] { spy };
        Feed(m, M.Left(LeftGrip, false), M.Right(RightGrip, false), stepMs: 50);
        Assert.Empty(spy.Starts);
        Assert.Empty(spy.Phases); // idle: never applied
        // Right grabs near.
        Feed(m, M.Left(LeftGrip, false), M.Right(RightGrip, true), stepMs: 50);
        Assert.Equal(new[] { ManipulationPhase.Near }, spy.Starts.Select(s => s.Phase));
        // Left joins: a re-start, two-handed.
        ManipulationState two = Feed(m, M.Left(LeftGrip, true), M.Right(RightGrip, true), stepMs: 50);
        Assert.Equal(ManipulationPhase.TwoHanded, two.Phase);
        Assert.Equal(ManipulationPhase.TwoHanded, spy.Starts[^1].Phase);
        // Left lets go: a re-start with the right hand alone.
        Feed(m, M.Left(LeftGrip, false), M.Right(RightGrip + new Vec3(0.02f, 0f, 0f), true), stepMs: 50);
        Assert.Equal(new[] { ManipulationPhase.Near, ManipulationPhase.TwoHanded, ManipulationPhase.Near }, spy.Starts.Select(s => s.Phase));
        // Set from code mid-grab: a re-start from the new transform, which is kept as it is.
        var moved = new ManipulationTransform(new Pose3(CCentre + new Vec3(0f, 0.2f, 0f)), 1f);
        m.Transform = moved;
        Assert.Equal(moved, spy.Starts[^1].Start);
        Assert.Equal(moved, m.Transform);
        // Replacing the list mid-grab starts the new one.
        var second = new Spy();
        m.TransformConstraints = new[] { second };
        Assert.Single(second.Starts);
        // Full release: no start, no apply.
        int startsBefore = second.Starts.Count, appliesBefore = second.Phases.Count;
        Feed(m, right: M.Right(RightGrip, false), stepMs: 50);
        Assert.Equal(startsBefore, second.Starts.Count);
        Assert.Equal(appliesBefore, second.Phases.Count);
        Assert.Equal(new[] { ManipulationPhase.Near, ManipulationPhase.TwoHanded, ManipulationPhase.Near }, spy.Phases);
    }

    [Fact]
    public void FixedDistanceHoldsAsTheWearerStepsBack()
    {
        ObjectManipulator m = Manipulator(CCentre);
        m.TransformConstraints = new[] { TransformConstraints.FixedDistance() };
        Feed(m, right: M.Right(RightGrip, false), stepMs: 50);
        Feed(m, right: M.Right(RightGrip, true), stepMs: 50);
        float d0 = CCentre.DistanceTo(M.Head.Position);
        // The wearer steps back 30 cm while holding it: it comes along, at the same distance.
        var stepped = new Pose3(M.Head.Position + new Vec3(0f, 0f, 0.3f), M.Head.Rotation);
        ManipulationState s = Feed(m, right: M.Right(RightGrip + new Vec3(0f, 0f, 0.1f), true), head: stepped, stepMs: 50);
        Assert.Equal(d0, s.Transform.Pose.Position.DistanceTo(stepped.Position), 1e-3f);
    }

    [Fact]
    public void ConstraintsApplyToFarGrabs()
    {
        Vec3 handAt = new(0.2f, 1.3f, -0.3f);
        Vec3 target = HandRay.Compute(M.Right(handAt, false), M.Head)!.Value.At(1.5f);
        var m = new ObjectManipulator(new ManipulationTransform(new Pose3(target)), new Vec3(0.1f, 0.1f, 0.1f));
        var spy = new Spy();
        m.TransformConstraints = new TransformConstraint[] { spy, TransformConstraints.MoveAxes(true, false, true) };
        Feed(m, right: M.Right(handAt, false), stepMs: 50);
        Assert.Equal(ManipulationPhase.Far, Feed(m, right: M.Right(handAt, true), stepMs: 50).Phase);
        Assert.Equal(ManipulationPhase.Far, Assert.Single(spy.Starts).Phase);
        // Sweep the ray up and to the left: the object slides along, but keeps its height.
        ManipulationState s = Feed(m, right: M.Right(handAt + new Vec3(-0.05f, 0.06f, 0f), true), stepMs: 50);
        Assert.Equal(ManipulationPhase.Far, s.Phase);
        Assert.Equal(ManipulationPhase.Far, spy.Phases[^1]);
        Assert.Equal(target.Y, s.Transform.Pose.Position.Y, 1e-4f);
        Assert.True(s.Transform.Pose.Position.DistanceTo(target) > 0.02f);
    }

    [Fact]
    public void ConstraintsApplyToHandleDrags()
    {
        ObjectManipulator m = Manipulator(CCentre);
        var spy = new Spy();
        m.Bounds = new BoundsControl { Visible = true };
        m.TransformConstraints = new[]
        {
            spy, TransformConstraints.OnlyIn(new HashSet<ManipulationPhase> { ManipulationPhase.Handle }, TransformConstraints.FixedRotationToWorld()),
        };
        BoundsHandle corner = m.Bounds.Handles(m.Box).First(h => h.Kind == BoundsHandleKind.Scale && h.Index == 7);
        Feed(m, right: M.Right(corner.Position, false), stepMs: 50);
        Assert.Equal(ManipulationPhase.Handle, Feed(m, right: M.Right(corner.Position, true), stepMs: 50).Phase);
        Assert.Equal(ManipulationPhase.Handle, Assert.Single(spy.Starts).Phase);
        ManipulationState s = Feed(m, right: M.Right(CCentre + (corner.Position - CCentre) * 1.5f, true), stepMs: 50);
        Assert.Equal(ManipulationPhase.Handle, spy.Phases[^1]);
        Assert.True(s.Transform.Scale > 1.2f);
    }
}
