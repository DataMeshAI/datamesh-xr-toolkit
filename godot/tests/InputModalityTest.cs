// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// XrInputModality on the simulator's 16 ms clock: synthetic mouse and key events switch the active modality after the
/// hold, the plugin's nodes report poke, ray and voice, a controller-driven hand is a controller; and an InputArbiter
/// shared by a far pointer, a pinch stick and the app.
/// </summary>
public partial class InputModalityTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        await Events();
        await Arbiter();
    }

    private async Task Events()
    {
        Check("no instance before one is added", XrInputModality.Instance == null);
        XrInputModality.ReportHand(HandSide.Right, InputModality.HandPoke); // a no-op without a node
        var modality = new XrInputModality { HoldMs = 100 };
        AddChild(modality);
        var changes = new List<int>();
        modality.ActiveChanged += m => changes.Add(m);
        Check("instance", XrInputModality.Instance == modality && modality.Active == null);

        GetViewport().PushInput(new InputEventMouseMotion { Position = new Vector2(10, 10), Relative = new Vector2(3, 0) });
        Check("mouse first: active at once", modality.Active == InputModality.Mouse && changes.Count == 1 && changes[0] == (int)InputModality.Mouse, modality.Active);

        // Arrow keys every frame: Focus after 100 ms (seven 16 ms frames), not before.
        long start = XrHandSource.LastTimeMs ?? 0;
        long switchedAt = -1;
        for (int i = 0; i < 12 && switchedAt < 0; i++)
        {
            GetViewport().PushInput(new InputEventKey { Keycode = Key.Down, PhysicalKeycode = Key.Down, Pressed = true });
            if (modality.Active == InputModality.Focus) switchedAt = XrHandSource.Clock() - start;
            await Frames(1);
        }
        Check("ui key switches to Focus after the hold", switchedAt >= 100 && switchedAt < 100 + 32, switchedAt);
        Check("one signal per change", changes.Count == 2 && changes[1] == (int)InputModality.Focus, string.Join(",", changes));

        // What each event means.
        Check("touch", XrInputModality.ModalityOf(new InputEventScreenTouch { Pressed = true }) == InputModality.SurfaceTouch);
        Check("drag", XrInputModality.ModalityOf(new InputEventScreenDrag()) == InputModality.SurfaceTouch);
        Check("emulated mouse ignored", XrInputModality.ModalityOf(new InputEventMouseButton { Device = (int)InputEvent.DeviceIdEmulation, Pressed = true }) == null);
        Check("key release ignored", XrInputModality.ModalityOf(new InputEventKey { Keycode = Key.Down, Pressed = false }) == null);
        Check("a letter is not focus", XrInputModality.ModalityOf(new InputEventKey { Keycode = Key.A, Pressed = true }) == null);
        Check("d-pad is focus", XrInputModality.ModalityOf(new InputEventJoypadButton { ButtonIndex = JoyButton.DpadLeft, Pressed = true }) == InputModality.Focus);
        Check("gamepad A is a controller", XrInputModality.ModalityOf(new InputEventJoypadButton { ButtonIndex = JoyButton.A, Pressed = true }) == InputModality.Controller);
        Check("small stick motion ignored", XrInputModality.ModalityOf(new InputEventJoypadMotion { Axis = JoyAxis.LeftX, AxisValue = 0.2f }) == null);
        Check("headset gamepad names", XrDevice.IsHeadsetGamepad("XREAL One Pro") && XrDevice.IsHeadsetGamepad("xreal") && !XrDevice.IsHeadsetGamepad("Xbox Controller") && !XrDevice.IsHeadsetGamepad(null));

        // A poke near a button reports HandPoke; a hand driven by a controller reports Controller.
        modality.Config = new ModalityConfig(holdMs: 0);
        var group = new XrButtonGroup { Position = new Vector3(0, 0, -0.4f) };
        AddChild(group);
        var button = new XrButton3D { Text = "A", Sounds = false };
        group.AddChild(button);
        sim.SetHand(true, new Vector3(-0.3f, -0.3f, -0.2f), Pose.Open);
        sim.SetHand(false, group.GlobalPosition + new Vector3(0, 0, 0.03f), Pose.Point);
        await Frames(3);
        Check("a fingertip near a button is a poke", modality.Active == InputModality.HandPoke, modality.Active);
        sim.Tracker(false).HandTrackingSource = XRHandTracker.HandTrackingSourceEnum.Controller;
        await Frames(2);
        Check("a hand from a controller is a controller", modality.Active == InputModality.Controller, modality.Active);
        sim.Tracker(false).HandTrackingSource = XRHandTracker.HandTrackingSourceEnum.Unobstructed;
        sim.SetHand(false, new Vector3(0.3f, -0.3f, -0.2f), Pose.Open);
        await Frames(2);

        // A far ray on the button reports HandRaycast.
        var pointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(pointer);
        for (int i = 0; i < 6; i++)
        {
            sim.AimAt(false, group.GlobalPosition, false);
            await Frames(1);
        }
        Check("a ray on a button is a ray", modality.Active == InputModality.HandRaycast, modality.Active);
        pointer.QueueFree();
        sim.SetHand(false, new Vector3(0.3f, -0.3f, -0.2f), Pose.Open);
        await Frames(2);

        // A transcript is voice.
        var voice = new XrVoiceCommands { Commands = new[] { new XrCommand("next", "Next") } };
        AddChild(voice);
        voice.Submit("next");
        Check("a transcript is voice", modality.Active == InputModality.Voice, modality.Active);
        modality.Override(InputModality.Mouse);
        Check("override", modality.Active == InputModality.Mouse);
        modality.Override(null);
        Check("override ends", modality.Active == InputModality.Voice, modality.Active);
        voice.QueueFree();
        group.QueueFree();
        modality.QueueFree();
        await Frames(2);
        Check("instance gone", XrInputModality.Instance == null);
    }

    private async Task Arbiter()
    {
        var group = new XrButtonGroup { Position = new Vector3(0, 0, -0.6f) };
        AddChild(group);
        var a = new XrButton3D { Text = "A", Sounds = false };
        group.AddChild(a);
        int clicks = 0, stickStarts = 0;
        a.Pressed += () => clicks++;
        var arbiter = new InputArbiter();
        var pointer = new XrFarPointer { Side = HandSide.Right, Arbiter = arbiter };
        AddChild(pointer);
        var stick = new XrPinchStick { Side = HandSide.Right, FollowCamera = false, Arbiter = arbiter };
        AddChild(stick);
        stick.Started += () => stickStarts++;
        Vector3 A = a.GlobalPosition, off = new(0.5f, 0.4f, -0.6f);
        sim.SetHand(true, new Vector3(-0.3f, -0.4f, -0.2f), Pose.Open);

        await Aim(A, false, 6);
        Check("the hovering pointer owns the hand", arbiter.Owner(HandSide.Right) == pointer && a.State.Hovered, arbiter.Owner(HandSide.Right));
        await Aim(A, true, 4);
        await Aim(A, false, 3);
        Check("a far click with the arbiter", clicks == 1 && stickStarts == 0, $"clicks {clicks} starts {stickStarts}");

        // Off every target: the pointer releases, and a pinch there places the stick, which then holds the hand.
        await Aim(off, false, 6);
        Check("no hit: released", arbiter.Owner(HandSide.Right) == null, arbiter.Owner(HandSide.Right));
        await Aim(off, true, 4);
        Check("the stick owns its pinch", stick.Active && arbiter.Owner(HandSide.Right) == stick, arbiter.Owner(HandSide.Right));
        // Dragging onto the button: the engaged stick keeps the hand, the pointer sees none.
        await Aim(A, true, 6);
        Check("an engaged stick keeps the hand", stick.Active && arbiter.Owner(HandSide.Right) == stick && pointer.Result?.Ray == null && !a.State.Hovered,
            arbiter.Owner(HandSide.Right));
        await Aim(A, false, 6);
        Check("released stick: the pointer takes the hand back", !stick.Active && arbiter.Owner(HandSide.Right) == pointer && a.State.Hovered,
            arbiter.Owner(HandSide.Right));

        // The app takes the hand with a higher priority while the pointer hovers: the pointer loses it, a pinch does nothing.
        const string app = "app object";
        Check("the app takes over", arbiter.Claim(HandSide.Right, app, 50, 0.4f));
        await Aim(A, false, 3);
        Check("the pointer sees no hand", pointer.Result?.Ray == null && !a.State.Hovered && arbiter.Owner(HandSide.Right) == (object)app);
        await Aim(A, true, 4);
        await Aim(A, false, 3);
        Check("no click and no stick while the app owns the hand", clicks == 1 && stickStarts == 1, $"clicks {clicks} starts {stickStarts}");
        arbiter.Release(HandSide.Right, app);
        await Aim(A, false, 3);
        Check("released by the app: the pointer is back", arbiter.Owner(HandSide.Right) == pointer && a.State.Hovered);

        // Without an arbiter, as before.
        pointer.Arbiter = null;
        stick.Arbiter = null;
        Check("unset releases", arbiter.Owner(HandSide.Right) == null);
        await Aim(A, true, 4);
        await Aim(A, false, 3);
        Check("no arbiter: the far click as before", clicks == 2 && stickStarts == 1, $"clicks {clicks} starts {stickStarts}");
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
