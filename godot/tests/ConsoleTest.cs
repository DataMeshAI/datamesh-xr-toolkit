// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// XrConsole on simulated hands (virtual 16 ms clock): a slot's first role works at once, a new role or a slot shown
/// again waits SwapArmMs hidden, a role change drops a hold in progress, neither a finger nor a pinch held through the
/// wait runs the new role, a hold slot ignores a short press, and a finger from behind presses nothing.
/// </summary>
public partial class ConsoleTest : XrTest
{
    private XrHandSim sim = null!;
    private XrConsole console = null!;
    private readonly List<string> ran = new();
    private static readonly Vector3 Away = new(0.3f, -0.3f, -0.2f);

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        console = new XrConsole { Position = new Vector3(0, 0, -0.4f) };
        AddChild(console);
        console.AddSlot(new Vector3(-0.07f, 0, 0));
        console.AddSlot(new Vector3(0.07f, 0, 0));
        for (int i = 0; i < 2; i++) console.Slot(i).Sounds = false;
        console.Ran += role => ran.Add(role);
        sim.SetHand(true, new Vector3(-0.3f, -0.3f, -0.2f), Pose.Open);
        sim.SetHand(false, Away, Pose.Open);
        console.SetSlot(0, "takeoff", "Take off", hold: false, visible: true);
        console.SetSlot(1, "reset", "Reset", hold: true, visible: true);
        await Frames(3);
        Check("two slots, in order", console.SlotCount == 2 && console.RoleOf(0) == "takeoff" && console.RoleOf(1) == "reset");
        Check("a slot's first role is armed at once", console.IsArmed(0) && console.IsArmed(1) && console.Slot(0).Visible);
        Check("a hold slot is a plain held button", console.Slot(1).Hold && console.Slot(1).Command == null && console.Slot(1).HoldMs == 600);

        await Poke(0);
        Check("a poke runs the slot's role", ran.SequenceEqual(new[] { "takeoff" }), string.Join(",", ran));

        // The same role again, every frame, changes nothing.
        for (int i = 0; i < 5; i++)
        {
            console.SetSlot(0, "takeoff", "Take off", false, true);
            await Frames(1);
        }
        Check("setting the same role again keeps it armed", console.IsArmed(0));

        // A new role: hidden and dead for SwapArmMs.
        console.SetSlot(0, "land", "Land", hold: true, visible: true);
        Check("a new role waits", !console.IsArmed(0) && !console.Slot(0).Visible);
        await Hold(0, 50);   // 0.8 s held, inside the wait
        Check("nothing runs while it waits", ran.Count == 1, string.Join(",", ran));
        await Frames((int)(console.SwapArmMs / 16) - 50);
        Check("armed after SwapArmMs", console.IsArmed(0) && console.Slot(0).Visible);
        await Poke(0);
        Check("a short press on a hold slot runs nothing", ran.Count == 1, string.Join(",", ran));
        await Hold(0, 50);
        Check("held 0.8 s, it runs its new role", ran.Last() == "land" && ran.Count == 2, string.Join(",", ran));

        // A hold in progress is dropped by a role change, and does not complete when the slot comes back.
        await Hold(1, 20, release: false);
        Check("holding reset", console.Slot(1).Progress > 0.3f, console.Slot(1).Progress);
        console.SetSlot(1, "restart", "Restart", hold: true, visible: true);
        await Frames(2);
        Check("the role change drops the hold", console.Slot(1).Progress == 0 && !console.Slot(1).IsDown, console.Slot(1).Progress);
        await Frames((int)(console.SwapArmMs / 16) + 40);
        Check("a finger left in the slot through the wait does not run the new role", ran.Count == 2 && console.IsArmed(1), string.Join(",", ran));
        await Pose3(Away, Pose.Open, 10);

        // From behind the face, out through the front: not a press.
        Vector3 at = console.ToGlobal(console.Slot(1).Position);
        for (float z = -0.04f; z <= 0.04f; z += 0.004f) await Pose3(at + new Vector3(0, 0, z), Pose.Point);
        await Pose3(Away, Pose.Open, 10);
        Check("a finger from behind presses nothing", ran.Count == 2 && !console.Slot(1).IsDown, string.Join(",", ran));

        // A pinch held on the slot through the wait does not run the new role either.
        await Pose3(at + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(at + new Vector3(0, 0, 0.02f), Pose.Pinch, 10);
        console.SetSlot(1, "skip", "Skip", hold: false, visible: true);
        await Frames((int)(console.SwapArmMs / 16) + 20);
        await Pose3(at + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(Away, Pose.Open, 10);
        Check("a pinch held through the wait runs nothing when it opens", ran.Count == 2 && console.IsArmed(1), string.Join(",", ran));

        // Hidden on request: no presses, and shown again it waits too (a finger may be where it appears).
        console.SetSlot(0, "land", "Land", true, visible: false);
        Check("a hidden slot is not armed", !console.IsArmed(0) && !console.Slot(0).Visible);
        console.SetSlot(0, "land", "Land", true, visible: true);
        await Frames(1);
        Check("shown again, it waits", !console.IsArmed(0) && !console.Slot(0).Visible);
        await Frames((int)(console.SwapArmMs / 16) + 2);
        Check("then it is armed", console.IsArmed(0) && console.Slot(0).Visible);
        await Frames(2);
    }

    private async Task Poke(int slot)
    {
        Vector3 at = console.ToGlobal(console.Slot(slot).Position);
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Pose3(at + new Vector3(0, 0, z), Pose.Point);
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Pose3(at + new Vector3(0, 0, z), Pose.Point);
        await Pose3(Away, Pose.Open, 10);
    }

    /// <summary>Pokes into <paramref name="slot"/> and stays pushed in for <paramref name="frames"/> frames.</summary>
    private async Task Hold(int slot, int frames, bool release = true)
    {
        Vector3 at = console.ToGlobal(console.Slot(slot).Position);
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Pose3(at + new Vector3(0, 0, z), Pose.Point);
        await Pose3(at + new Vector3(0, 0, -0.012f), Pose.Point, frames);
        if (!release) return;
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Pose3(at + new Vector3(0, 0, z), Pose.Point);
        await Pose3(Away, Pose.Open, 10);
    }

    private async Task Pose3(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
}
