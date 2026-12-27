// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Solvers;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The solver nodes on the simulated head and hands (virtual 16 ms clock): follow rests ahead and below the gaze and
/// catches up after a turn; a pinned near menu stays, unpinned it follows; a solver chain places content; the hand constraint holds content beside a
/// raised palm and hides when the palm goes down.
/// </summary>
public partial class SolversTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        var sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        sim.SetHand(true, new Vector3(-0.25f, -0.4f, -0.3f), Pose.Open);
        sim.SetHand(false, new Vector3(0.25f, -0.4f, -0.3f), Pose.Open);

        // Follow: starts at its rest spot 0.45 m ahead, 15 degrees below the gaze, facing the eye.
        var follow = new XrFollow();
        AddChild(follow);
        var near = new XrNearMenu();
        AddChild(near);
        await Frames(3);
        Vector3 f = follow.GlobalPosition;
        Check("follow rests ahead and below the gaze", Mathf.IsEqualApprox(f.Length(), 0.45f, 0.01f) && f.Z < -0.4f && f.Y < -0.08f && f.Y > -0.15f, f);
        Check("follow faces the eye", follow.GlobalBasis.Z.Dot(-f.Normalized()) > 0.95f, follow.GlobalBasis.Z);
        // A small turn stays inside the view cone: nothing moves.
        sim.HeadTransform = new Transform3D(new Basis(Vector3.Up, Mathf.DegToRad(10)), Vector3.Zero);
        await Frames(20);
        Check("inside the cone it stays put", follow.GlobalPosition.IsEqualApprox(f) && !follow.CatchingUp, follow.GlobalPosition);
        // Pin the near menu, then turn 90 degrees left: follow catches up, the pinned menu stays.
        Vector3 pinnedAt = near.GlobalPosition;
        near.Pinned = true;
        sim.HeadTransform = new Transform3D(new Basis(Vector3.Up, Mathf.DegToRad(90)), Vector3.Zero);
        await Frames(3);
        Check("out of the cone it catches up", follow.CatchingUp);
        await Frames(60);
        f = follow.GlobalPosition;
        Check("follow ends up ahead after the turn", f.X < -0.4f && Mathf.Abs(f.Z) < 0.05f && !follow.CatchingUp, f);
        Check("pinned near menu stays", near.GlobalPosition.IsEqualApprox(pinnedAt), near.GlobalPosition);
        Check("toggle unpins", !near.TogglePin() && !near.Pinned);
        await Frames(60);
        Check("unpinned near menu follows again", near.GlobalPosition.DistanceTo(f) < 0.02f, near.GlobalPosition);
        sim.HeadTransform = Transform3D.Identity;
        await Frames(60);

        // A solver chain: 0.8 m ahead of the head, facing the user; it moves with the head (smoothed once at the end).
        var chained = new XrSolverChain { Chain = new SolverChain(new[] { PoseSteps.FixedDistance(0.8f), PoseSteps.FaceUser() }) };
        AddChild(chained);
        await Frames(30);
        Vector3 cp = chained.GlobalPosition;
        Check("chain places the content", Mathf.IsEqualApprox(cp.Length(), 0.8f, 0.02f) && chained.GlobalBasis.Z.Dot(-cp.Normalized()) > 0.95f, cp);
        sim.HeadTransform = new Transform3D(Basis.Identity, new Vector3(0.3f, 0, 0));
        await Frames(30);
        Check("chain follows the head", chained.GlobalPosition.X > cp.X + 0.2f, chained.GlobalPosition);
        sim.HeadTransform = Transform3D.Identity;
        chained.Chain = null;
        await Frames(2);

        // Hand constraint: beside the raised left palm (on the side toward the body's centre), hidden otherwise.
        var held = new XrHandConstraint { Side = HandSide.Left, SizeM = new Vector2(0.1f, 0.08f) };
        AddChild(held);
        var palm = new Vector3(-0.1f, -0.12f, -0.35f);
        await Frames(3);
        Check("hidden without a raised palm", !held.Active && !held.Visible);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(40);
        Vector3 h = held.GlobalPosition;
        Check("held beside the raised palm", held.Active && held.Visible && h.X > palm.X + 0.05f && h.DistanceTo(palm) < 0.15f, h);
        Check("held content faces the eye", held.GlobalBasis.Z.Dot(-h.Normalized()) > 0.9f, held.GlobalBasis.Z);
        sim.SetHand(false, new Vector3(0.1f, -0.12f, -0.35f), Pose.PalmUp);
        await Frames(30);
        Check("the other palm does not take it", held.GlobalPosition.DistanceTo(h) < 0.01f);
        sim.SetHand(true, palm, Pose.Open);
        await Frames(40);
        Check("hidden after the palm goes down", !held.Active && !held.Visible);
        held.OnlyWhenPalmUp = false;
        await Frames(10);
        Check("without the palm-up rule it follows the tracked hand", held.Active && held.Visible);
        sim.SetTracked(true, false);
        await Frames(2);
        Check("and hides when the hand is lost", !held.Active && !held.Visible);
    }
}
