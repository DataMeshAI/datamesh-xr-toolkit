// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>The pinch stick through simulated hands: axes while dragging, release, lost-hand grace, must open again.</summary>
public partial class StickTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        var sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var stick = new XrPinchStick { Side = HandSide.Left, FollowCamera = false, RingUpright = true };
        AddChild(stick);
        int starts = 0, ends = 0;
        stick.Started += () => starts++;
        stick.Ended += () => ends++;
        var p = new Vector3(-0.2f, -0.25f, -0.4f);
        sim.SetHand(false, new Vector3(0.3f, -0.3f, -0.3f), Pose.Open);
        sim.SetHand(true, p, Pose.Open);
        await Frames(3);
        Check("idle stick", !stick.Active && stick.Axes == Vector3.Zero && stick.Tracked);

        sim.SetHand(true, p, Pose.Pinch);
        await Frames(2);
        Check("pinch places the stick", stick.Active && starts == 1 && stick.State.Anchor != null, stick.State);
        Check("ring and pole shown", stick.GetNode<MeshInstance3D>("Ring").Visible && stick.GetNode<MeshInstance3D>("Dot").Visible);
        for (int i = 1; i <= 10; i++)
        {
            sim.SetHand(true, p + new Vector3(0.006f * i, 0, 0), Pose.Pinch);
            await Frames(1);
        }
        await Frames(30);
        Check("drag right deflects x", stick.Axes.X > 0.8f && Mathf.Abs(stick.Axes.Y) < 0.05f && Mathf.Abs(stick.Axes.Z) < 0.05f, stick.Axes);

        // Lost for 160 ms: the stick survives (axes zero meanwhile) and resumes.
        sim.SetTracked(true, false);
        await Frames(10);
        Check("short loss keeps the stick", stick.Active && stick.Axes == Vector3.Zero && stick.Tracked, stick.State);
        sim.SetHand(true, p + new Vector3(0, 0.06f, 0), Pose.Pinch);
        await Frames(30);
        Check("resumes after a short loss", stick.Active && stick.Axes.Y > 0.5f, stick.Axes);
        Check("drag up deflects y", Mathf.Abs(stick.Axes.X) < 0.3f, stick.Axes);

        // Lost for 480 ms: released; still pinching when it returns, so no new stick until the fingers open.
        sim.SetTracked(true, false);
        await Frames(30);
        Check("long loss releases", !stick.Active && ends == 1 && !stick.Tracked, stick.State);
        sim.SetHand(true, p, Pose.Pinch);
        await Frames(5);
        Check("must open before a new stick", !stick.Active && starts == 1, stick.State);
        sim.SetHand(true, p, Pose.Open);
        await Frames(2);
        sim.SetHand(true, p, Pose.Pinch);
        await Frames(2);
        Check("new stick after opening", stick.Active && starts == 2, stick.State);
        sim.SetHand(true, p, Pose.Open);
        await Frames(2);
        Check("opening ends it", !stick.Active && ends == 2 && stick.Axes == Vector3.Zero, stick.State);

        // Release() from code.
        sim.SetHand(true, p, Pose.Pinch);
        await Frames(2);
        stick.Release();
        await Frames(2);
        Check("released from code, stays off while pinched", !stick.Active && ends == 3, stick.State);
        sim.SetHand(true, p, Pose.Open);
        await Frames(2);

        // Rotated frame: with the node turned 90 degrees left, a drag toward -Z is "right".
        stick.RotationDegrees = new Vector3(0, 90, 0);
        sim.SetHand(true, p, Pose.Pinch);
        await Frames(2);
        sim.SetHand(true, p + new Vector3(0, 0, -0.06f), Pose.Pinch);
        await Frames(30);
        Check("axes follow the frame", stick.Axes.X > 0.8f, stick.Axes);
        sim.SetHand(true, p, Pose.Open);
        await Frames(2);

        // FollowHand: 12 cm out and 3 cm back leaves half; the ring moves with the centre. Changing a setting keeps it on.
        stick.RotationDegrees = Vector3.Zero;
        stick.FollowHand = true;
        stick.DeadZoneM = 0.008f;
        sim.SetHand(true, p, Pose.Pinch);
        await Frames(2);
        sim.SetHand(true, p + new Vector3(0.12f, 0, 0), Pose.Pinch);
        await Frames(30);
        float ring = stick.GetNode<MeshInstance3D>("Ring").GlobalPosition.X - stick.State.Anchor!.Value.X;
        Check("the ring follows an overshooting hand", stick.FollowHand && stick.Axes.X > 0.99f && Mathf.Abs(ring - 0.06f) < 0.003f, ring);
        sim.SetHand(true, p + new Vector3(0.09f, 0, 0), Pose.Pinch);
        await Frames(30);
        Check("moving back eases the stick at once", stick.Axes.X is > 0.3f and < 0.55f, stick.Axes);
    }
}
