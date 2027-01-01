// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The far ray through the real tracker path (simulated hands and head, virtual 16 ms clock): hover, pinch clicks once
/// on release, a pinch already held does nothing, leaving the button cancels, a far press never starts a stick, a
/// blocking panel and a group's bounds stop the ray, a moving and rotated group still clicks, near input wins (a
/// pinch at a button clicks once, not twice), and the press slop keeps a slipping ray's hold and tap on their button.
/// </summary>
public partial class FarPointerTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var group = new XrButtonGroup { Position = new Vector3(0, 0, -0.6f), Bounds = new Rect2(-0.15f, -0.05f, 0.3f, 0.1f) };
        AddChild(group);
        var a = new XrButton3D { Text = "A", Position = new Vector3(-0.07f, 0, 0), Sounds = false };
        var b = new XrButton3D { Text = "B", Position = new Vector3(0.07f, 0, 0), Sounds = false };
        group.AddChild(a);
        group.AddChild(b);
        var behind = new XrButtonGroup { Position = new Vector3(0, 0, -0.9f) };
        AddChild(behind);
        var c = new XrButton3D { Text = "C", Sounds = false };
        behind.AddChild(c);
        var pointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(pointer);
        var stick = new XrPinchStick { Side = HandSide.Right, FollowCamera = false };
        AddChild(stick);
        int clicksA = 0, clicksB = 0, clicksC = 0, stickStarts = 0;
        a.Pressed += () => clicksA++;
        b.Pressed += () => clicksB++;
        c.Pressed += () => clicksC++;
        stick.Started += () => stickStarts++;
        Vector3 A = a.GlobalPosition, B = b.GlobalPosition, C = c.GlobalPosition;
        sim.SetHand(true, new Vector3(-0.3f, -0.4f, -0.2f), Pose.Open);

        // Hover, pinch, release.
        await Aim(A, false, 6);
        Check("ray hits A", pointer.Result?.Hit is { Target: 0, Button: 0 } && pointer.HitGroup == group, pointer.Result?.Hit);
        Check("hovered button glows", a.State.Hovered && !b.State.Hovered, a.State);
        await Aim(A, true, 5);
        Check("pinch presses the button under the ray", a.IsDown, a.State);
        Check("a far press is not a stick", !stick.Active && stickStarts == 0, stick.State);
        Check("no click while held", clicksA == 0);
        await Aim(A, false, 3);
        Check("release clicks once", clicksA == 1 && clicksB == 0 && clicksC == 0, $"A {clicksA} B {clicksB} C {clicksC}");

        // A pinch already held when the ray arrives does nothing.
        await Aim(new Vector3(0.4f, 0.3f, -0.6f), true, 30);
        await Aim(B, true, 6);
        await Aim(B, false, 3);
        Check("a pinch held before reaching the button does nothing", clicksB == 0, clicksB);
        await Aim(B, false, 20);

        // Leaving the pressed button cancels.
        await Aim(B, true, 4);
        Check("B pressed", b.IsDown);
        await Aim(A, true, 4);
        await Aim(A, false, 3);
        Check("leaving the pressed button cancels", clicksA == 1 && clicksB == 0, $"A {clicksA} B {clicksB}");
        await Aim(B, false, 20);

        // The group's bounds stop the ray between its buttons: C, put on the ray behind the gap, is not reached...
        Vector3 gap = group.GlobalPosition;
        await Aim(gap, false, 20);
        if (pointer.Result?.Ray is { } ray) behind.GlobalPosition = gap + new Vector3(ray.Direction.X, ray.Direction.Y, ray.Direction.Z) * 0.3f;
        C = c.GlobalPosition;
        await Aim(gap, false, 4);
        Check("bounds stop the ray", pointer.Result?.Hit is { Target: 0, Button: null }, pointer.Result?.Hit);
        await Aim(gap, true, 5);
        await Aim(gap, false, 3);
        Check("nothing behind the bounds is clicked", clicksC == 0, clicksC);
        // ...and is reached without them.
        group.Bounds = new Rect2();
        await Aim(C, false, 20);
        await Aim(C, true, 5);
        await Aim(C, false, 3);
        Check("without bounds the ray reaches C", clicksC == 1, clicksC);
        group.Bounds = new Rect2(-0.15f, -0.05f, 0.3f, 0.1f);

        // A blocking panel in front of A stops the ray.
        var wall = XrPanel.Create(new Vector2(0.12f, 0.12f), 0.01f, Colors.Black, Colors.White);
        wall.BlocksFarRay = true;
        AddChild(wall);
        await Aim(A, false, 20);
        // On the ray, 10 cm in front of A.
        if (pointer.Result is { Ray: { } toA, Hit: { } hitA }) wall.GlobalPosition = toA.At(hitA.DistanceM - 0.1f).ToGodot();
        await Aim(A, false, 4);
        Check("the panel is hit, not A", pointer.Result?.Hit is { Button: null } h && h.DistanceM < 0.5f && !a.State.Hovered, pointer.Result?.Hit);
        await Aim(A, true, 5);
        await Aim(A, false, 3);
        Check("a blocking panel occludes the button", clicksA == 1, clicksA);
        wall.BlocksFarRay = false;
        await Aim(A, false, 20);
        await Aim(A, true, 5);
        await Aim(A, false, 3);
        Check("a panel that does not block lets the ray through", clicksA == 2, clicksA);
        wall.Visible = false;

        // A moving, rotated group: the press survives the motion and the release clicks.
        var moving = new XrButtonGroup { Position = new Vector3(0.1f, 0.15f, -0.7f), RotationDegrees = new Vector3(-10, 25, 5) };
        AddChild(moving);
        var m = new XrButton3D { Text = "M", Sounds = false };
        moving.AddChild(m);
        int clicksM = 0;
        m.Pressed += () => clicksM++;
        await Aim(m.GlobalPosition, false, 20);
        for (int i = 0; i < 12; i++)
        {
            moving.Position += new Vector3(0.002f, 0.001f, 0);
            moving.RotationDegrees += new Vector3(0, 0.5f, 0);
            await Aim(m.GlobalPosition, i >= 2, 1);
        }
        Check("moving button stays pressed", m.IsDown, m.State);
        await Aim(m.GlobalPosition, false, 3);
        Check("moving, rotated button clicks once", clicksM == 1, clicksM);
        moving.Visible = false;

        // Near input wins: a pinch made at B (2 cm in front of it) clicks it once, and the ray is off meanwhile.
        await Aim(B, false, 20);
        sim.SetHand(false, B + new Vector3(0, 0, 0.02f), Pose.Open);
        await Frames(4);
        Check("near the panel the ray is off", pointer.NearActive && !pointer.GetNode<MeshInstance3D>("Beam").Visible);
        sim.SetHand(false, B + new Vector3(0, 0, 0.02f), Pose.Pinch);
        await Frames(5);
        sim.SetHand(false, B + new Vector3(0, 0, 0.02f), Pose.Open);
        await Frames(4);
        Check("a near pinch with a far pointer clicks once", clicksB == 1 && clicksA == 2, $"A {clicksA} B {clicksB}");
        sim.SetHand(false, new Vector3(0.3f, -0.4f, -0.2f), Pose.Open);
        await Frames(4);
        group.Visible = false;
        behind.Visible = false;
        await Slip(pointer);
    }

    /// <summary>
    /// The press slop (<see cref="XrFarPointer.PressSlopDeg"/>, 1 degree: about 11 mm at the row's 0.64 m from the eye):
    /// a pinch whose ray slips a little off its button still holds and clicks it; beyond the slop it cancels; a slide
    /// onto the neighbour never fires the neighbour.
    /// </summary>
    private async Task Slip(XrFarPointer pointer)
    {
        Check("the node's slop starts at 1 degree", pointer.PressSlopDeg == 1f, pointer.PressSlopDeg);
        // A hold button and a tap button side by side, 2 cm apart.
        var row = new XrButtonGroup { Position = new Vector3(0, -0.2f, -0.6f) };
        AddChild(row);
        var hold = new XrButton3D { Text = "Hold", Position = new Vector3(-0.065f, 0, 0), Hold = true, HoldMs = 600, Sounds = false };
        var tap = new XrButton3D { Text = "Tap", Position = new Vector3(0.065f, 0, 0), Sounds = false };
        row.AddChild(hold);
        row.AddChild(tap);
        int held = 0, tapped = 0;
        hold.Pressed += () => held++;
        tap.Pressed += () => tapped++;
        await Frames(2);
        Vector3 H = hold.GlobalPosition, T = tap.GlobalPosition;
        // 5 mm off a face's edge (within the slop) and 25 mm off (beyond it), to the left of each button.
        Vector3 leftOf(Vector3 c, float m) => c - new Vector3(0.055f + m, 0, 0);

        // Within the slop: the hold completes and fires once; the tap clicks once.
        await Aim(H, false, 20);
        await Aim(H, true, 4);
        await Aim(leftOf(H, 0.005f), true, 45);
        Check("a hold whose ray slips within the slop completes once", held == 1 && hold.IsDown, $"held {held} down {hold.IsDown}");
        await Aim(leftOf(H, 0.005f), false, 3);
        Check("and its release adds nothing", held == 1, held);
        await Aim(T, false, 20);
        await Aim(T, true, 4);
        await Aim(leftOf(T, 0.005f), true, 4);
        Check("a tap whose ray slips within the slop stays pressed", tap.IsDown, tap.State);
        await Aim(leftOf(T, 0.005f), false, 3);
        Check("and clicks once on release", tapped == 1, tapped);

        // Beyond the slop: cancelled, also after coming back, until the pinch is released.
        await Aim(H, false, 20);
        await Aim(H, true, 4);
        await Aim(leftOf(H, 0.025f), true, 4);
        Check("beyond the slop the hold is cancelled", !hold.IsDown && hold.Progress == 0, hold.Progress);
        await Aim(H, true, 45);
        await Aim(H, false, 3);
        Check("and stays cancelled when the ray comes back", held == 1, held);
        await Aim(T, false, 20);
        await Aim(T, true, 4);
        await Aim(leftOf(T, 0.025f), true, 4);
        await Aim(leftOf(T, 0.025f), false, 3);
        Check("a tap released beyond the slop clicks nothing", tapped == 1, tapped);

        // A slide onto the neighbour, resting there longer than the hold and released there, fires neither.
        await Aim(H, false, 20);
        await Aim(H, true, 4);
        await Aim(T, true, 45);
        await Aim(T, false, 3);
        Check("a hold slid onto the neighbour fires neither", held == 1 && tapped == 1, $"held {held} tapped {tapped}");
        await Aim(T, false, 20);
        await Aim(T, true, 4);
        await Aim(H, true, 45);
        await Aim(H, false, 3);
        Check("a tap slid onto a hold button fires neither", held == 1 && tapped == 1, $"held {held} tapped {tapped}");

        // With the slop at 0 the small slip cancels.
        pointer.PressSlopDeg = 0;
        await Aim(T, false, 20);
        await Aim(T, true, 4);
        await Aim(leftOf(T, 0.005f), true, 4);
        await Aim(leftOf(T, 0.005f), false, 3);
        Check("without a slop the small slip cancels", tapped == 1, tapped);
        pointer.PressSlopDeg = 1;
        row.Visible = false;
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
