// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Input;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Which way the user is interacting right now (<see cref="Active"/>), from Godot's input and the add-on's own nodes,
/// through the core's <see cref="InputModalityTracker"/>. Add one to the scene; without it nothing is tracked and every
/// node behaves as before.
/// </summary>
/// <remarks>
/// <para>What it reports:</para>
/// <list type="bullet">
/// <item>Mouse buttons and motion: <see cref="InputModality.Mouse"/>. Touches and drags on a screen:
/// <see cref="InputModality.SurfaceTouch"/>. Events the engine emulates from the other (mouse from touch, touch from
/// mouse) are ignored.</item>
/// <item>Keys bound to a <c>ui_*</c> action (arrows, Tab, Enter, Escape, ...) and the gamepad D-pad:
/// <see cref="InputModality.Focus"/>, except while an <see cref="XrHandSim"/> drives hands from the keyboard.</item>
/// <item>Other gamepad buttons and sticks, and the buttons of an XR controller tracker:
/// <see cref="InputModality.Controller"/>. A headset that registers itself as a gamepad
/// (<see cref="XrDevice.IsHeadsetGamepad"/>) and the hand-interaction profile (hands seen as controllers) are not
/// controllers.</item>
/// <item><see cref="XrButtonGroup"/> and <see cref="XrHandMenu"/> buttons a fingertip or pinch is near or pressing:
/// <see cref="InputModality.HandPoke"/>. An <see cref="XrFarPointer"/> ray on a target:
/// <see cref="InputModality.HandRaycast"/>. A hand whose tracker says it is driven by a controller
/// (<c>XRHandTracker.HandTrackingSource</c> is <c>Controller</c>) reports <see cref="InputModality.Controller"/>
/// instead. Each <see cref="XrVoiceCommands.Submit"/>: <see cref="InputModality.Voice"/>.</item>
/// </list>
/// <para>
/// Report anything else yourself with <see cref="Report"/>. The clock is <see cref="XrHandSource.Clock"/>
/// (<c>Time.GetTicksMsec</c> unless a simulator or test replaced it). The plugin's nodes report to the instance that
/// entered the tree last (<see cref="Instance"/>).
/// </para>
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrInputModality : Node
{
    /// <summary>Emitted when <see cref="Active"/> changes: the new modality as an <c>int</c>, or -1 for none.</summary>
    [Signal] public delegate void ActiveChangedEventHandler(int modality);

    private static readonly StringName[] FocusActions =
    {
        "ui_up", "ui_down", "ui_left", "ui_right", "ui_accept", "ui_select", "ui_cancel", "ui_focus_next", "ui_focus_prev",
        "ui_page_up", "ui_page_down", "ui_home", "ui_end",
    };

    private static readonly StringName LeftHand = "/user/hand_tracker/left", RightHand = "/user/hand_tracker/right";
    private static readonly List<XrInputModality> Instances = new();

    private readonly Dictionary<XRPositionalTracker, XRPositionalTracker.ButtonPressedEventHandler> controllers = new();
    private ModalityConfig config = new();
    private InputModalityTracker tracker;

    /// <summary>Creates the node with the default <see cref="ModalityConfig"/>.</summary>
    public XrInputModality() => tracker = NewTracker(config);

    /// <summary>The node the add-on's nodes report to: the one that entered the tree last, or null when there is none.</summary>
    public static XrInputModality? Instance => Instances.Count > 0 ? Instances[^1] : null;

    /// <summary>The settings (the core's defaults; tune per device). Setting it starts the tracker over.</summary>
    public ModalityConfig Config
    {
        get => config;
        set
        {
            config = value ?? new ModalityConfig();
            InputModality? before = tracker.Active;
            tracker = NewTracker(config);
            if (before != null) Changed(null);
        }
    }

    /// <summary>How long a new modality must keep being reported before it becomes active, milliseconds.</summary>
    [Export] public long HoldMs { get => config.HoldMs; set => Config = config with { HoldMs = value }; }

    /// <summary>The tracker (for its <see cref="InputModalityTracker.ActiveChanged"/> event, or to report from your own code).</summary>
    public InputModalityTracker Tracker => tracker;

    /// <summary>The modality in use: null until the first report, or as set by <see cref="Override"/>.</summary>
    public InputModality? Active => tracker.Active;

    /// <summary>Reports one effective input in <paramref name="modality"/> (see <see cref="InputModalityTracker.Report"/>).</summary>
    public void Report(InputModality modality) => tracker.Report(modality);

    /// <summary>Fixes <see cref="Active"/> until called again with null (see <see cref="InputModalityTracker.Override"/>).</summary>
    public void Override(InputModality? modality) => tracker.Override(modality);

    /// <summary>
    /// Reports <paramref name="modality"/> (a hand modality) for the hand on <paramref name="side"/> to
    /// <see cref="Instance"/>: <see cref="InputModality.Controller"/> when that hand is driven by a controller. Does
    /// nothing without an instance.
    /// </summary>
    public static void ReportHand(HandSide side, InputModality modality)
    {
        if (Instance is not { } node) return;
        node.Report(IsControllerHand(side) ? InputModality.Controller : modality);
    }

    /// <summary>Reports <paramref name="modality"/> to <see cref="Instance"/>; does nothing without an instance.</summary>
    public static void ReportShared(InputModality modality) => Instance?.Report(modality);

    /// <summary>Whether the hand tracker on <paramref name="side"/> says its joints come from a controller, not a hand.</summary>
    public static bool IsControllerHand(HandSide side) =>
        XRServer.GetTracker(side == HandSide.Left ? LeftHand : RightHand) is XRHandTracker t
        && t.HandTrackingSource == XRHandTracker.HandTrackingSourceEnum.Controller;

    /// <summary>
    /// The modality of one Godot input event, or null for events that say nothing (key releases, keys that are not
    /// <c>ui_*</c> actions, emulated pointer events, a headset's own gamepad).
    /// </summary>
    public static InputModality? ModalityOf(InputEvent e)
    {
        switch (e)
        {
            case InputEventMouseButton or InputEventMouseMotion:
                return e.Device == InputEvent.DeviceIdEmulation ? null : InputModality.Mouse;
            case InputEventScreenTouch or InputEventScreenDrag:
                return e.Device == InputEvent.DeviceIdEmulation ? null : InputModality.SurfaceTouch;
            case InputEventKey key:
                // The simulator's keys (Tab, Space, ...) move simulated hands: they are not focus input.
                if (!key.Pressed || XrHandSim.DrivesKeyboard) return null;
                for (int i = 0; i < FocusActions.Length; i++)
                    if (InputMap.HasAction(FocusActions[i]) && key.IsAction(FocusActions[i])) return InputModality.Focus;
                return null;
            case InputEventJoypadButton button:
                if (!button.Pressed || XrDevice.IsHeadsetGamepad(Godot.Input.GetJoyName(button.Device))) return null;
                return button.ButtonIndex is JoyButton.DpadUp or JoyButton.DpadDown or JoyButton.DpadLeft or JoyButton.DpadRight
                    ? InputModality.Focus
                    : InputModality.Controller;
            case InputEventJoypadMotion motion:
                if (Mathf.Abs(motion.AxisValue) < 0.5f || XrDevice.IsHeadsetGamepad(Godot.Input.GetJoyName(motion.Device))) return null;
                return InputModality.Controller;
            default:
                return null;
        }
    }

    /// <inheritdoc />
    public override void _EnterTree()
    {
        Instances.Add(this);
        XRServer.TrackerAdded += OnTrackerAdded;
        XRServer.TrackerRemoved += OnTrackerRemoved;
        foreach (Variant v in XRServer.GetTrackers((int)XRServer.TrackerType.Controller).Values)
            if (v.As<GodotObject>() is XRPositionalTracker t) Watch(t);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        Instances.Remove(this);
        XRServer.TrackerAdded -= OnTrackerAdded;
        XRServer.TrackerRemoved -= OnTrackerRemoved;
        foreach (var (t, handler) in controllers)
            if (IsInstanceValid(t)) t.ButtonPressed -= handler;
        controllers.Clear();
    }

    /// <inheritdoc />
    public override void _Input(InputEvent @event)
    {
        if (ModalityOf(@event) is InputModality m) Report(m);
    }

    private InputModalityTracker NewTracker(ModalityConfig c)
    {
        var t = new InputModalityTracker(c, () => XrHandSource.Clock());
        t.ActiveChanged += Changed;
        return t;
    }

    private void Changed(InputModality? m) => EmitSignal(SignalName.ActiveChanged, m is InputModality v ? (int)v : -1);

    private void OnTrackerAdded(StringName name, long type)
    {
        if (type == (long)XRServer.TrackerType.Controller && XRServer.GetTracker(name) is XRPositionalTracker t) Watch(t);
    }

    private void OnTrackerRemoved(StringName name, long type)
    {
        foreach (var (t, handler) in controllers)
        {
            if (!IsInstanceValid(t) || t.Name != name) continue;
            t.ButtonPressed -= handler;
            controllers.Remove(t);
            return;
        }
    }

    private void Watch(XRPositionalTracker t)
    {
        if (controllers.ContainsKey(t)) return;
        XRPositionalTracker.ButtonPressedEventHandler handler = _ =>
        {
            // Hands seen through the hand-interaction profile press "buttons" too: they are hands, not controllers.
            if (t.Profile.ToString().Contains("hand_interaction", StringComparison.Ordinal)) return;
            Report(InputModality.Controller);
        };
        t.ButtonPressed += handler;
        controllers[t] = handler;
    }
}
