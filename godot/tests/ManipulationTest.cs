// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Solvers.Manipulation;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Object manipulation through the real tracker path (simulated hands and head, virtual 16 ms clock): a near grab moves
/// the cube and emits the grab signals, a grab claims the hand from a stick, the app bar's Adjust shows the handles and
/// Done hides them (pinching the bar never grabs the cube), a corner handle drag scales it, a far grab moves it along
/// the ray (and the cube stops a far pointer's ray, so a button behind it is not clicked), a blocking panel stops a far grab (also after it goes away mid-pinch), a pinch that slips off the cube as it closes still grabs it (far-grab grace), two hands scale it, a constraint
/// set from code locks an axis, a transform set by code while idle is the new start, Remove emits its signal, and an
/// arbiter that gives the hand to another owner keeps the cube still (disabling mid-grab frees it), and a far press on a
/// button survives the cube flickering in and out of the ray behind it. On a flat card at any scale a ray grabs the
/// corner it aims at and the middle grabs no handle.
/// </summary>
public partial class ManipulationTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        Vector3 home = new(0, -0.05f, -0.5f);
        var cube = new Node3D { Name = "Cube", Position = home };
        AddChild(cube);
        Use(new BoxMesh { Size = new Vector3(0.1f, 0.1f, 0.1f) }, box => cube.AddChild(new MeshInstance3D { Mesh = box }));
        var manipulator = new XrObjectManipulator { HalfExtents = new Vector3(0.05f, 0.05f, 0.05f) };
        cube.AddChild(manipulator);
        var bounds = new XrBoundsControl();
        manipulator.AddChild(bounds);
        var bar = new XrAppBar { AdjustText = "Adjust", DoneText = "Done", RemoveText = "Remove" };
        manipulator.AddChild(bar);
        var stick = new XrPinchStick { Side = HandSide.Right, FollowCamera = false };
        AddChild(stick);
        int started = 0, ended = 0, adjustPressed = 0, donePressed = 0, removePressed = 0, stickStarts = 0;
        manipulator.GrabStarted += () => started++;
        manipulator.GrabEnded += () => ended++;
        bar.AdjustPressed += () => adjustPressed++;
        bar.DonePressed += () => donePressed++;
        bar.RemovePressed += () => removePressed++;
        stick.Started += () => stickStarts++;
        sim.SetHand(true, new Vector3(-0.3f, -0.4f, -0.2f), Pose.Open);
        Vector3 rest = new(0.25f, -0.35f, -0.3f);
        await Hold(rest, Pose.Open, 4);
        Check("idle, handles hidden at first", !manipulator.IsGrabbed && !bounds.Visible && bar.AdjustButton?.Text == "Adjust", manipulator.State?.Phase);
        Check("the app bar sits under the cube, facing the user", bar.GlobalPosition.Y < home.Y - 0.05f - 0.04f && bar.GlobalBasis.Z.Dot(Vector3.Back) > 0.99f, bar.GlobalTransform);

        // Near grab: pinch at the front face, move 10 cm right, let go.
        Vector3 face = home + new Vector3(0, 0, 0.06f);
        await Hold(face, Pose.Open, 4);
        await Hold(face, Pose.Pinch, 3);
        Check("a pinch at the cube grabs it near", manipulator.State?.Phase == ManipulationPhase.Near && started == 1, manipulator.State?.Phase);
        for (int i = 1; i <= 10; i++) await Hold(face + new Vector3(0.01f * i, 0, 0), Pose.Pinch, 1);
        await Frames(1);
        Check("the cube moves with the hand", Mathf.Abs(cube.GlobalPosition.X - 0.1f) < 0.005f && Mathf.Abs(cube.GlobalPosition.Y - home.Y) < 0.005f, cube.GlobalPosition);
        Check("a grab is not a stick", !stick.Active && stickStarts == 0, stick.State);
        await Hold(face + new Vector3(0.1f, 0, 0), Pose.Open, 3);
        Check("letting go ends the grab once", !manipulator.IsGrabbed && started == 1 && ended == 1, $"{started} {ended}");
        await Hold(rest, Pose.Open, 6);

        // The app bar: pinch Adjust; the handles appear, the cube is not grabbed.
        await Press(bar.AdjustButton!);
        Check("Adjust shows the handles", adjustPressed == 1 && bounds.Visible && bar.Adjusting && bar.AdjustButton!.Text == "Done", $"{adjustPressed} {bounds.Visible}");
        Check("pinching the bar never grabs the cube", started == 1, started);
        await Frames(1);
        Check("all 20 handles are drawn", CountHandles(bounds) == 20, CountHandles(bounds));

        // Drag the +x+y+z corner outward: the cube scales about its centre.
        Vector3 centre = cube.GlobalPosition;
        Vector3 corner = centre + new Vector3(0.05f, 0.05f, 0.05f);
        Vector3 outward = (corner - centre).Normalized();
        await Hold(corner, Pose.Open, 4);
        await Hold(corner, Pose.Pinch, 3);
        Check("a pinch at a corner grabs the handle", manipulator.State?.Phase == ManipulationPhase.Handle && manipulator.State?.Handle?.Index == 7, manipulator.State?.Phase);
        for (int i = 1; i <= 8; i++) await Hold(corner + outward * (0.005f * i), Pose.Pinch, 1);
        await Frames(1);
        float expected = (corner - centre).Length() + 0.04f;
        expected /= (corner - centre).Length();
        Check("the corner drag scales the cube", Mathf.Abs(cube.Scale.X - expected) < 0.03f && cube.GlobalPosition.IsEqualApprox(centre), $"{cube.Scale} expected {expected}");
        await Hold(corner + outward * 0.04f, Pose.Open, 3);
        await Hold(rest, Pose.Open, 6);

        // Done hides them again.
        await Press(bar.AdjustButton!);
        Check("Done hides the handles", donePressed == 1 && !bounds.Visible && !bar.Adjusting && bar.AdjustButton!.Text == "Adjust", $"{donePressed} {bounds.Visible}");
        await Frames(1);
        Check("hidden handles are not drawn", !bounds.IsVisibleInTree());
        Check("still no grab from the bar", started == 2, started);

        // Far grab: move the cube out of reach (near input wins within 7 cm), aim at it, pinch, swing the ray 10 cm right.
        cube.GlobalPosition += new Vector3(0, 0, -0.3f);
        await Frames(1);
        Vector3 at = cube.GlobalPosition;
        var pointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(pointer);
        var behind = new XrButtonGroup();
        AddChild(behind);
        var hidden = new XrButton3D { Text = "Behind", Sounds = false };
        behind.AddChild(hidden);
        int behindClicks = 0;
        hidden.Pressed += () => behindClicks++;
        await Aim(at, false, 20);
        if (manipulator.State?.Rays.TryGetValue(HandSide.Right, out Ray3 ray) == true) behind.GlobalPosition = (at + (at - ray.Origin.ToGodot()).Normalized() * 0.3f);
        await Aim(at, false, 6);
        Check("the cube stops the far pointer's ray", pointer.Result?.Hit is { Button: null } && !hidden.State.Hovered, pointer.Result?.Hit);
        await Aim(at, true, 4);
        Check("a pinch with the ray on the cube grabs it from afar", manipulator.State?.Phase == ManipulationPhase.Far, manipulator.State?.Phase);
        for (int i = 1; i <= 10; i++) await Aim(at + new Vector3(0.01f * i, 0, 0), true, 1);
        await Aim(at + new Vector3(0.1f, 0, 0), true, 20);
        Check("the far-grabbed cube follows the ray", cube.GlobalPosition.X - at.X > 0.06f, cube.GlobalPosition);
        await Aim(at + new Vector3(0.1f, 0, 0), false, 3);
        Check("far release", !manipulator.IsGrabbed && ended == 3, ended);
        Check("the button behind the cube was not clicked", behindClicks == 0, behindClicks);
        behind.Visible = false;
        pointer.QueueFree();

        // A blocking panel in front of the cube stops a far grab, also after it goes away while the pinch is held.
        at = cube.GlobalPosition;
        await Aim(at, false, 20);
        var wall = XrPanel.Create(new Vector2(0.3f, 0.3f), 0.01f, Colors.Black, Colors.White);
        wall.BlocksFarRay = true;
        AddChild(wall);
        if (manipulator.State?.Rays.TryGetValue(HandSide.Right, out Ray3 toCube) == true && manipulator.Box?.Intersect(toCube) is float t)
            wall.GlobalPosition = toCube.At(t - 0.1f).ToGodot();
        await Aim(at, false, 4);
        Check("the panel hides the cube from the ray", manipulator.State?.Hovered.Contains(HandSide.Right) == false, manipulator.State?.Hovered.Count);
        await Aim(at, true, 5);
        Check("no far grab through a blocking panel", !manipulator.IsGrabbed && started == 3, started);
        wall.BlocksFarRay = false;
        await Aim(at, true, 5);
        Check("a pinch that began on the panel stays off the cube", !manipulator.IsGrabbed && started == 3, started);
        await Aim(at, false, 3);
        await Aim(at, true, 4);
        Check("a fresh pinch grabs it again", manipulator.IsGrabbed && started == 4, started);
        await Aim(at, false, 3);
        wall.Visible = false;

        // Far-grab grace: the ray is on the cube's edge with the fingers open and just beside it on the pinch's first
        // frame (closing the fingers moved it); the pinch still grabs the cube. Not with FarGrabGraceMs 0, and not when
        // a blocking panel is where the ray went.
        // Both points on the cube's front face plane, at its left edge: the ray comes from the right, so past the point
        // beside the cube it only moves farther from it.
        at = cube.GlobalPosition;
        OrientedBox slipBox = manipulator.Box!.Value;
        Vec3 slipFace = slipBox.Pose.Position + slipBox.Pose.Rotation.Rotate(new Vec3(0, 0, slipBox.HalfExtents.Z));
        Vec3 slipLeft = slipBox.Pose.Rotation.Rotate(new Vec3(-1, 0, 0));
        Vector3 onEdge = (slipFace + slipLeft * (slipBox.HalfExtents.X - 0.01f)).ToGodot(), beside = (slipFace + slipLeft * (slipBox.HalfExtents.X + 0.02f)).ToGodot();
        await Aim(at, false, 20);
        await Aim(onEdge, false, 6);
        Check("the ray is on the cube's edge", manipulator.State?.Hovered.Contains(HandSide.Right) == true, manipulator.State?.Hovered.Count);
        await Aim(beside, true, 1);
        Check("a pinch that slips off the cube as it closes still grabs it (grace)", manipulator.State?.Phase == ManipulationPhase.Far, manipulator.State?.Phase);
        await Aim(beside, false, 3);
        manipulator.FarGrabGraceMs = 0;
        await Aim(onEdge, false, 6);
        await Aim(beside, true, 3);
        Check("without the grace it misses", !manipulator.IsGrabbed, manipulator.State?.Phase);
        await Aim(beside, false, 3);
        manipulator.FarGrabGraceMs = 200;
        var slipWall = XrPanel.Create(new Vector2(0.05f, 0.05f), 0.01f, Colors.Black, Colors.White);
        slipWall.BlocksFarRay = true;
        AddChild(slipWall);
        await Aim(onEdge, false, 6);
        await Aim(beside, false, 1);
        if (manipulator.State?.Rays.TryGetValue(HandSide.Right, out Ray3 slipped) == true)
            slipWall.GlobalPosition = slipped.At(((at.ToXr() - slipped.Origin).Dot(slipped.Direction)) - 0.15f).ToGodot();
        await Aim(onEdge, false, 6);
        await Aim(beside, true, 3);
        Check("a blocking panel where the ray slipped stops the grace grab", !manipulator.IsGrabbed, manipulator.State?.Phase);
        await Aim(beside, false, 3);
        slipWall.Visible = false;
        await Aim(at, false, 6);

        // Two hands, one on each side face, pull apart: the cube scales up.
        centre = cube.GlobalPosition;
        float half = 0.05f * cube.Scale.X;
        float before = cube.Scale.X;
        Vector3 l = centre - new Vector3(half + 0.01f, 0, 0), r = centre + new Vector3(half + 0.01f, 0, 0);
        await Both(l, r, Pose.Open, 4);
        await Both(l, r, Pose.Pinch, 3);
        Check("two hands hold the cube", manipulator.State?.Phase == ManipulationPhase.TwoHanded, manipulator.State?.Phase);
        for (int i = 1; i <= 10; i++) await Both(l - new Vector3(0.005f * i, 0, 0), r + new Vector3(0.005f * i, 0, 0), Pose.Pinch, 1);
        await Frames(1);
        float ratio = (r - l).Length() + 0.1f;
        ratio /= (r - l).Length();
        Check("pulling apart scales it", Mathf.Abs(cube.Scale.X / before - ratio) < 0.03f, $"{cube.Scale.X / before} expected {ratio}");
        await Both(l - new Vector3(0.05f, 0, 0), r + new Vector3(0.05f, 0, 0), Pose.Open, 3);
        sim.SetHand(true, new Vector3(-0.3f, -0.4f, -0.2f), Pose.Open);
        await Hold(rest, Pose.Open, 6);

        // A transform set by code while idle is the new start; a constraint from code keeps the height.
        cube.GlobalPosition = home;
        await Frames(2);
        Check("a transform set while idle moves the bounds", manipulator.Box is { } box && box.Centre.ToGodot().IsEqualApprox(home), manipulator.Box?.Centre);
        manipulator.TransformConstraints = new[] { TransformConstraints.MoveAxes(true, false, true) };
        half = 0.05f * cube.Scale.X;
        face = home + new Vector3(0, 0, half + 0.01f);
        await Hold(face, Pose.Open, 4);
        await Hold(face, Pose.Pinch, 3);
        for (int i = 1; i <= 10; i++) await Hold(face + new Vector3(0.005f * i, 0.01f * i, 0), Pose.Pinch, 1);
        await Frames(1);
        Check("moveAxes keeps the height, x still moves", Mathf.Abs(cube.GlobalPosition.Y - home.Y) < 0.001f && cube.GlobalPosition.X - home.X > 0.04f, cube.GlobalPosition);
        await Hold(face + new Vector3(0.05f, 0.1f, 0), Pose.Open, 3);
        manipulator.TransformConstraints = System.Array.Empty<TransformConstraint>();
        await Hold(rest, Pose.Open, 6);

        // Remove only emits the signal.
        await Press(bar.RemoveButton!);
        Check("Remove emits its signal", removePressed == 1 && cube.IsInsideTree(), removePressed);

        // An arbiter that gives the right hand to someone else keeps the cube still; releasing it hands it back.
        var arbiter = new InputArbiter();
        manipulator.Arbiter = arbiter;
        object other = new();
        arbiter.Claim(HandSide.Right, other, 100, 0f, engaged: true);
        Vector3 was = cube.GlobalPosition;
        half = 0.05f * cube.Scale.X;
        face = was + new Vector3(0, 0, half + 0.01f);
        await Hold(face, Pose.Open, 4);
        await Hold(face, Pose.Pinch, 3);
        for (int i = 1; i <= 5; i++) await Hold(face + new Vector3(0.01f * i, 0, 0), Pose.Pinch, 1);
        Check("a hand another owner has does not grab", !manipulator.IsGrabbed && cube.GlobalPosition.IsEqualApprox(was), manipulator.State?.Phase);
        await Hold(face, Pose.Open, 3);
        arbiter.Release(HandSide.Right, other);
        await Hold(face, Pose.Open, 3);
        await Hold(face, Pose.Pinch, 3);
        Check("with the hand free, the manipulator claims it and grabs", manipulator.IsGrabbed && Equals(arbiter.Owner(HandSide.Right), manipulator), arbiter.Owner(HandSide.Right));
        int endedBefore = ended;
        manipulator.Enabled = false;
        Check("disabling mid-grab ends it once and frees the hand", ended == endedBefore + 1 && arbiter.Owner(HandSide.Right) == null, $"{ended - endedBefore} {arbiter.Owner(HandSide.Right)}");
        await Hold(face, Pose.Open, 3);
        manipulator.Enabled = true;
        manipulator.Arbiter = null;

        // A far press on a button while the cube flickers in and out of the ray behind it clicks once and grabs nothing.
        var farPointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(farPointer);
        var front = new XrButtonGroup { Position = new Vector3(0.1f, 0.1f, -0.6f) };
        AddChild(front);
        var frontButton = new XrButton3D { Text = "Front", Sounds = false };
        front.AddChild(frontButton);
        int frontClicks = 0, startedBefore = started;
        frontButton.Pressed += () => frontClicks++;
        Vector3 target = frontButton.GlobalPosition;
        await Aim(target, false, 20);
        Vector3 beyond = target + (target - (farPointer.Result?.Ray?.Origin.ToGodot() ?? Vector3.Zero)).Normalized() * 0.3f;
        for (int i = 0; i < 12; i++)
        {
            cube.GlobalPosition = i % 2 == 0 ? beyond : beyond + new Vector3(0.5f, 0, 0);
            await Aim(target, i >= 2, 1);
        }
        await Aim(target, false, 4);
        Check("a far press survives an object flickering behind it", frontClicks == 1 && started == startedBefore, $"{frontClicks} {started - startedBefore}");
        front.Visible = false;
        farPointer.QueueFree();

        CheckHandleHitAreas();
    }

    /// <summary>
    /// On a flat upright card at every scale, a ray at a front corner or just inside it grabs that corner (not a side's
    /// rotate handle), and a ray at the middle grabs no handle, so the card itself can be grabbed.
    /// </summary>
    private void CheckHandleHitAreas()
    {
        var control = new BoundsControl();
        var upright = new ManipulationConstraints(KeepUpright: true);
        var half = new Vec3(0.083f, 0.052f, 0.01f);
        var eye = new Vec3(0.05f, 1.55f, 0.1f);
        string bad = "";
        foreach (float scale in new[] { 0.25f, 0.5f, 1f, 2f, 4f })
        {
            OrientedBox box = OrientedBox.Of(new ManipulationTransform(new Pose3(new Vec3(0, 1.5f, -0.5f), Quat.Identity), scale), half);
            for (int i = 4; i < 8; i++)
            {
                Vec3 corner = box.Corners[i];
                Vec3 local = box.Pose.InverseTransformPoint(corner);
                Vec3 inward = new Vec3(-local.X, -local.Y, 0).Normalized();
                foreach (float inset in new[] { 0f, 0.005f, control.FarRadius(box) * 0.3f })
                {
                    Vec3 aim = corner + inward * inset;
                    var hit = control.HitTest(box, new Ray3(eye, (aim - eye).Normalized()), upright);
                    if (hit is not { } h || h.Handle.Kind != BoundsHandleKind.Scale || (h.Handle.Index != i && h.Handle.Index != i - 4))
                        bad += $" scale {scale} corner {i} inset {inset}: {hit?.Handle.Index};";
                }
            }
            if (control.HitTest(box, new Ray3(eye, (box.Centre - eye).Normalized()), upright) is { } m) bad += $" scale {scale} middle: {m.Handle.Index};";
        }
        Check("a ray grabs the corner it aims at, and the middle of a card at any scale", bad.Length == 0, bad);
    }

    private static int CountHandles(XrBoundsControl bounds)
    {
        int n = 0;
        for (int i = 0; i < 20; i++) if (bounds.GetNode<MeshInstance3D>($"Handle{i}").Visible) n++;
        return n;
    }

    /// <summary>Pinches at a button 2 cm in front of its face and lets go.</summary>
    private async Task Press(XrButton3D button)
    {
        Vector3 at = button.GlobalPosition + button.GlobalBasis.Z * 0.02f;
        await Hold(at, Pose.Open, 4);
        await Hold(at, Pose.Pinch, 5);
        await Hold(at, Pose.Open, 4);
        // Past the buttons' aim grace, so the next pinch is not taken as one at the button.
        await Hold(new Vector3(0.25f, -0.35f, -0.3f), Pose.Open, 16);
    }

    private async Task Hold(Vector3 at, Pose pose, int frames)
    {
        for (int i = 0; i < frames; i++)
        {
            sim.SetHand(false, at, pose);
            await Frames(1);
        }
    }

    private async Task Both(Vector3 left, Vector3 right, Pose pose, int frames)
    {
        for (int i = 0; i < frames; i++)
        {
            sim.SetHand(true, left, pose);
            sim.SetHand(false, right, pose);
            await Frames(1);
        }
    }

    private async Task Aim(Vector3 at, bool pinch, int frames)
    {
        for (int i = 0; i < frames; i++)
        {
            sim.AimAt(false, at, pinch);
            await Frames(1);
        }
    }
}
