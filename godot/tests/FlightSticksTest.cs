// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The game kit's two-hand flight sticks through simulated hands: the rules a flight game checks with fake hands
/// (slanted pushes and drift do not yaw, a sideways push only yaws, letting go does not twist, short losses carry on,
/// a lost hand gives 0 at once and must pinch again), a button pinch starts no stick, the right hand's radial shaping
/// and its frame.
/// </summary>
public partial class FlightSticksTest : XrTest
{
    private XrHandSim sim = null!;
    private XrFlightSticks sticks = null!;
    private readonly Vector3 lp = new(-0.2f, -0.28f, -0.42f), rp = new(0.2f, -0.28f, -0.42f);

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        sticks = new XrFlightSticks();
        AddChild(sticks);
        sticks.LeftStick.FollowCamera = sticks.RightStick.FollowCamera = false;
        sim.SetHand(true, lp, Pose.Open);
        sim.SetHand(false, rp, Pose.Open);
        await Frames(3);
        Check("idle", !sticks.Axes.Active && sticks.Axes.Throttle == 0, sticks.Axes);
        Check("children", sticks.GetNode<XrPinchStick>("Left").RingUpright && !sticks.GetNode<XrPinchStick>("Right").RingUpright);

        foreach ((Vector3 by, string label) in new[]
        {
            (new Vector3(0.022f, 0.06f, 0), "slanted climb (20 degrees) does not yaw"),
            (new Vector3(-0.022f, 0.06f, 0), "slanted climb to the left does not yaw"),
            (new Vector3(-0.016f, -0.045f, 0), "slanted descent does not yaw"),
        })
        {
            (float yaw, float throttle) = await Push(by);
            Check(label, yaw == 0 && throttle > 0.6f, $"yaw {yaw} throttle {throttle}");
        }
        (float driftYaw, float driftThrottle) = await Push(new Vector3(0.014f, 0.003f, 0));
        Check("a drifting hand does not yaw or climb", driftYaw == 0 && driftThrottle == 0, $"{driftYaw} {driftThrottle}");
        (float sideYaw, float sideThrottle) = await Push(new Vector3(0.06f, 0.015f, 0));
        Check("a sideways push only yaws", sideYaw > 0.5f && sideThrottle == 0, $"{sideYaw} {sideThrottle}");
        (float bothYaw, float bothThrottle) = await Push(new Vector3(0.045f, 0.045f, 0));
        Check("up and right climbs and yaws", bothYaw > 0.2f && bothThrottle > 0.4f, $"{bothYaw} {bothThrottle}");

        // Letting go: the pinch point slides 2 cm up and right while the fingers open.
        sim.SetHand(true, lp, Pose.Pinch);
        await Frames(10);
        float twist = 0;
        for (int i = 0; i < 6; i++)
        {
            sim.SetHand(true, lp + new Vector3(0.004f * i, 0.004f * i, 0), Pose.Pinch, 0.005f + 0.006f * i);
            await Frames(1);
            twist = Math.Max(twist, Math.Max(Math.Abs(sticks.Axes.Yaw), Math.Abs(sticks.Axes.Throttle)));
        }
        sim.SetHand(true, lp, Pose.Open);
        await Frames(5);
        Check("letting go does not twist", twist < 0.02f && !sticks.Axes.LeftActive, twist);

        // Short loss: 0 at once, the stick stays, and it climbs again.
        sim.SetHand(true, lp, Pose.Pinch);
        await Frames(2);
        sim.SetHand(true, lp + new Vector3(0, 0.06f, 0), Pose.Pinch);
        await Frames(40);
        Check("climbing", sticks.Axes.Throttle > 0.8f, sticks.Axes);
        sim.SetTracked(true, false);
        await Frames(1);
        Check("a lost hand gives 0 at once", sticks.Axes.Throttle == 0 && sticks.Axes.LeftActive, sticks.Axes);
        await Frames(8);
        sim.SetHand(true, lp + new Vector3(0, 0.06f, 0), Pose.Pinch);
        await Frames(3);
        Check("a short loss carries on", sticks.Axes.Throttle > 0.8f, sticks.Axes);
        // Long loss: released; back while still pinching, nothing until a new pinch.
        sim.SetTracked(true, false);
        await Frames(30);
        Check("a long loss releases", !sticks.Axes.LeftActive, sticks.Axes);
        sim.SetHand(true, lp + new Vector3(0, 0.06f, 0), Pose.Pinch);
        await Frames(5);
        Check("back still pinching: no stick", !sticks.Axes.LeftActive && sticks.Axes.Throttle == 0, sticks.Axes);
        sim.SetHand(true, lp, Pose.Open);
        await Frames(3);

        // A pinch that presses a button starts no stick.
        var group = new XrButtonGroup { Position = rp + new Vector3(0, 0.1f, 0) };
        AddChild(group);
        var button = new XrButton3D { Text = "Land", Sounds = false };
        group.AddChild(button);
        int presses = 0;
        button.Pressed += () => presses++;
        await Frames(2);
        Vector3 at = group.ToGlobal(button.Position) + new Vector3(0, 0, 0.02f);
        sim.SetHand(false, at, Pose.Open);
        await Frames(3);
        sim.SetHand(false, at, Pose.Pinch);
        await Frames(5);
        Check("a button pinch starts no stick", button.IsDown && !sticks.Axes.RightActive, sticks.Axes);
        sim.SetHand(false, at, Pose.Open);
        await Frames(3);
        Check("the button clicked", presses == 1, presses);
        group.QueueFree();
        sim.SetHand(false, rp, Pose.Open);
        await Frames(3);

        // Right hand, radial: 5 cm forward and 3 cm right keeps its direction.
        FlightAxes radial = await PushRight(new Vector3(0.03f, 0, -0.05f));
        Check("radial forward and right", radial.Pitch > 0.75f && radial.Roll > 0.4f && Math.Abs(radial.Roll / radial.Pitch - 0.6f) < 0.08f, radial);
        sticks.RightRadial = false;
        FlightAxes perAxis = await PushRight(new Vector3(0.03f, 0, -0.05f));
        Check("per axis: the minor axis keeps less", perAxis.Pitch > 0.7f && perAxis.Roll < radial.Roll - 0.03f, perAxis);
        sticks.RightRadial = true;
        // A map turned 90 degrees left: the hand forward is right on the map.
        sticks.RightFrame = () => new Basis(Vector3.Up, Mathf.Pi / 2);
        FlightAxes turned = await PushRight(new Vector3(0, 0, -0.05f));
        Check("the right frame turns the axes", turned.Roll > 0.75f && Math.Abs(turned.Pitch) < 0.05f, turned);
        sticks.RightFrame = null;

        // Release from code: a still-pinching hand must open first.
        sim.SetHand(true, lp, Pose.Pinch);
        await Frames(3);
        sticks.Release();
        await Frames(3);
        Check("released from code", !sticks.Axes.Active && !sticks.LeftStick.Active, sticks.Axes);
        sim.SetHand(true, lp, Pose.Open);
        await Frames(2);
    }

    /// <summary>Pinch the left hand, move it by <paramref name="by"/> over 10 frames, hold, open: the peak |yaw| and |throttle|.</summary>
    private async Task<(float Yaw, float Throttle)> Push(Vector3 by)
    {
        sim.SetHand(true, lp, Pose.Pinch);
        await Frames(2);
        float yaw = 0, throttle = 0;
        for (int i = 1; i <= 50; i++)
        {
            sim.SetHand(true, lp + by * Math.Min(i, 10) / 10f, Pose.Pinch);
            await Frames(1);
            yaw = Math.Max(yaw, Math.Abs(sticks.Axes.Yaw));
            throttle = Math.Max(throttle, Math.Abs(sticks.Axes.Throttle));
        }
        sim.SetHand(true, lp, Pose.Open);
        await Frames(4);
        return (yaw, throttle);
    }

    /// <summary>Pinch the right hand, move it by <paramref name="by"/>, hold 40 frames: the axes at the end; then open.</summary>
    private async Task<FlightAxes> PushRight(Vector3 by)
    {
        sim.SetHand(false, rp, Pose.Pinch);
        await Frames(2);
        for (int i = 1; i <= 10; i++)
        {
            sim.SetHand(false, rp + by * i / 10f, Pose.Pinch);
            await Frames(1);
        }
        await Frames(40);
        FlightAxes a = sticks.Axes;
        sim.SetHand(false, rp, Pose.Open);
        await Frames(4);
        return a;
    }
}
