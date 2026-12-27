// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Solvers;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The palm-up hand menu: hold one hand open with the palm toward your eyes and the <see cref="Commands"/> appear as
/// buttons on a panel beside it; the other hand's index finger pokes them (the click fires on release). Built on the
/// core's <see cref="HandMenuEngine"/> (palm up, hand constraint, poke), with the same layout as the Kotlin toolkit:
/// two columns up to four commands, three after that, eight at most (further commands are not shown).
/// </summary>
/// <remarks>
/// <para>
/// Every headset family the add-on targets has a system gesture that starts like the menu's (an open palm toward the
/// eye, then a pinch opens the system UI). <see cref="Profile"/> holds the mitigations (one hand only, hide while its
/// hand pinches, a longer dwell); with <see cref="AutoProfile"/> it follows <see cref="XrDevice.Family"/>. These are
/// starting points: tune them on each device you ship on.
/// </para>
/// <para>
/// Place the node anywhere in the scene (it moves itself to the hand; its parent's transform is not used). Buttons are
/// <see cref="XrButton3D"/>s the menu drives itself: a pinch at them does nothing, and button groups and far pointers
/// leave them alone (a shown menu stops far rays). Turn on <see cref="FarSelect"/> to select them with the other
/// hand's ray and pinch instead.
/// </para>
/// <para>
/// With an <see cref="Arbiter"/> the menu claims the selecting hand (the one that does not hold the menu) while it is
/// over the menu, and keeps it while it presses a button; the hand that holds the menu is not claimed. Buttons it
/// pokes report <see cref="InputModality.HandPoke"/> to <see cref="XrInputModality"/>.
/// </para>
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrHandMenu : Node3D, IXrArbitrated
{
    /// <summary>Emitted when the menu appears.</summary>
    [Signal] public delegate void ShownEventHandler();

    /// <summary>Emitted when the menu hides.</summary>
    [Signal] public delegate void HiddenEventHandler();

    /// <summary>Emitted when a button is clicked, with its command's id (after the command ran).</summary>
    [Signal] public delegate void CommandClickedEventHandler(string commandId);

    /// <summary>The menus in the tree, for far pointers.</summary>
    internal static readonly List<XrHandMenu> All = new();

    /// <summary>The size of one dp at a card's usual scale (0.868 mm), metres.</summary>
    public const float CardMetresPerDp = 0.000868f;

    private readonly List<XrButton3D> buttons = new();
    private readonly Func<int, bool> enabledAt;
    private IReadOnlyList<XrCommand> commands = Array.Empty<XrCommand>();
    private HandMenuEngine engine = new();
    private PalmUpConfig palmUp = new();
    private PokeConfig poke = new();
    private HandConstraintConfig constraint = HandConstraintConfig.Default;
    private XrHandMenuProfile profile = XrHandMenuProfile.Default;
    private XrDeviceFamily? profileFamily;
    private bool farSelect, built, shown;
    private XrPanel? back;
    private InputArbiter? arbiter;
    private bool lastPressing;
    private FarTarget[]? menuTarget;

    /// <summary>Creates the menu; it updates with button groups, before sticks, so a poke can claim the hand.</summary>
    public XrHandMenu()
    {
        ProcessPriority = -10;
        enabledAt = i => i < commands.Count && commands[i].Enabled;
    }

    /// <summary>The commands shown, in order (eight at most). Assigning rebuilds the buttons.</summary>
    public IReadOnlyList<XrCommand> Commands
    {
        get => commands;
        set
        {
            commands = value ?? Array.Empty<XrCommand>();
            if (IsInsideTree()) Build();
        }
    }

    /// <summary>
    /// The menu's scale: metres per layout dp. The default, <see cref="HandMenuEngine.HandMenuScale"/> times a card's
    /// 0.868 mm per dp, gives buttons of about 33 mm. Tune on your device.
    /// </summary>
    [Export]
    public float MetresPerDp
    {
        get => metresPerDp;
        set
        {
            metresPerDp = value;
            if (IsInsideTree()) Build();
        }
    }

    private float metresPerDp = HandMenuEngine.HandMenuScale * CardMetresPerDp;

    /// <summary>Choose <see cref="Profile"/> from <see cref="XrDevice.Family"/> (on by default; setting a profile turns it off).</summary>
    [Export] public bool AutoProfile { get; set; } = true;

    /// <summary>
    /// The system-gesture mitigations in effect: which hand raises the menu, pinch suppression and the dwell (which
    /// replaces <see cref="PalmUp"/>'s <c>DwellMs</c>). Setting it turns <see cref="AutoProfile"/> off.
    /// </summary>
    public XrHandMenuProfile Profile
    {
        get => profile;
        set
        {
            AutoProfile = false;
            Apply(value);
        }
    }

    /// <summary>Palm-up thresholds (the core's defaults; its <c>DwellMs</c> comes from <see cref="Profile"/>).</summary>
    public PalmUpConfig PalmUp { get => palmUp; set { palmUp = value; Rebuild(); } }

    /// <summary>Poke thresholds (the core's defaults; tune per device).</summary>
    public PokeConfig Poke { get => poke; set { poke = value; Rebuild(); } }

    /// <summary>Where the menu sits beside the palm (the core's defaults; tune per device).</summary>
    public HandConstraintConfig Constraint { get => constraint; set { constraint = value; Rebuild(); } }

    /// <summary>
    /// Also select buttons with the other hand's ray and pinch (off by default). Poke wins while that hand's fingertip
    /// is over the menu and close to it.
    /// </summary>
    [Export] public bool FarSelect { get => farSelect; set { farSelect = value; Rebuild(); } }

    /// <summary>
    /// An app-level owner of the hands shared with other engines, or null (the default) for the behaviour without one.
    /// When set, the menu claims the selecting hand while the menu is up and that hand's fingertip is over it (within
    /// the poke's near distance; with <see cref="FarSelect"/>, also while that hand's ray is on it), engaged while it
    /// presses a button, and releases it otherwise; a hand another owner has is treated as lost. See
    /// <see cref="InputArbiter"/>.
    /// </summary>
    public InputArbiter? Arbiter
    {
        get => arbiter;
        set
        {
            if (value == arbiter) return;
            arbiter?.Release(HandSide.Left, this);
            arbiter?.Release(HandSide.Right, this);
            arbiter = value;
        }
    }

    /// <summary>The priority of the menu's claims on <see cref="Arbiter"/> (higher wins). Default 10: UI in front of content.</summary>
    [Export] public int ArbiterPriority { get; set; } = 10;

    /// <summary>What the engine reported in the last update, or null before the first one.</summary>
    public HandMenuEngine.HandMenuState? State { get; private set; }

    /// <summary>Whether the menu is up.</summary>
    public bool IsShown => shown;

    /// <summary>The hand holding the menu while it is up, else null.</summary>
    public HandSide? Side => shown ? State?.Side : null;

    /// <summary>The buttons, one per shown command.</summary>
    public IReadOnlyList<XrButton3D> Buttons => buttons;

    /// <summary>The backing panel.</summary>
    public XrPanel? Panel => back;

    /// <summary>The menu's face in its local frame while it is up, for far pointers to stop at; null when hidden.</summary>
    internal RectM? BlockingBounds
    {
        get
        {
            if (!shown || State == null) return null;
            float hw = State.WidthDp * MetresPerDp / 2, hh = State.HeightDp * MetresPerDp / 2;
            return new RectM(-hw, -hh, hw, hh);
        }
    }

    /// <inheritdoc />
    public override void _EnterTree()
    {
        All.Add(this);
        XrArbitration.Join(this);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        All.Remove(this);
        XrArbitration.Leave(this, arbiter);
        engine.Reset();
        shown = false;
    }

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        Visible = false;
        Build();
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (AutoProfile && XrDevice.Family is var family && family != profileFamily)
        {
            profileFamily = family;
            Apply(XrHandMenuProfile.For(family));
        }
        HandsFrame hands = XrArbitration.FrameFor(this, XrHandSource.Shared);
        HandMenuEngine.HandMenuState s = engine.Update(hands, buttons.Count, enabledAt, MetresPerDp);
        State = s;
        if (s.Shown != shown)
        {
            shown = s.Shown;
            Visible = shown;
            EmitSignal(shown ? SignalName.Shown : SignalName.Hidden);
        }
        if (shown && s.Pose is Pose3 pose) GlobalTransform = pose.ToGodot();
        if (shown && back != null)
        {
            // Follow the theme (an override, or the blend mode once the XR session starts).
            XrColors colors = XrStyle.Theme.Colors;
            back.Fill = colors.Panel.ToGodot();
            back.Border = colors.Edge.ToGodot();
        }
        HandSide poking = s.Side == HandSide.Left ? HandSide.Right : HandSide.Left;
        IReadOnlyList<PressVisual> visuals = s.Visuals;
        bool pressing = false, hovering = false;
        for (int i = 0; i < buttons.Count; i++)
        {
            PressVisual v = i < visuals.Count ? visuals[i] : PressVisual.Idle;
            bool down = v.Phase == PressPhase.Pressed;
            pressing |= down;
            hovering |= v.Phase != PressPhase.Idle;
            bool clicked = s.Clicked == i;
            buttons[i].Apply(v, down, clicked, poking, hands.TimeMs);
            if (clicked && buttons[i].Command is { } c) EmitSignal(SignalName.CommandClicked, c.Id);
        }
        if (pressing) XrHandClaims.Claim(poking);
        lastPressing = pressing;
        if (shown && hovering) XrInputModality.ReportHand(poking, InputModality.HandPoke);
    }

    void IXrArbitrated.ArbiterTurn(InputArbiter a, HandsFrame hands)
    {
        if (!shown || State?.Side is not HandSide menuSide || BlockingBounds is not RectM bounds)
        {
            a.Release(HandSide.Left, this);
            a.Release(HandSide.Right, this);
            return;
        }
        HandSide selecting = menuSide == HandSide.Left ? HandSide.Right : HandSide.Left;
        a.Release(menuSide, this);
        HandFrame? hand = hands.Hand(selecting);
        Pose3 pose = GlobalTransform.ToXr();
        float? distance = null;
        if (hand is { Tracked: true } && hand[HandJoint.IndexTip] is Pose3 tip)
        {
            Vec3 local = pose.InverseTransformPoint(tip.Position);
            const float edge = 0.01f;
            if (Math.Abs(local.Z) <= poke.NearDistanceM && local.X >= bounds.Left - edge && local.X <= bounds.Right + edge
                && local.Y >= bounds.Bottom - edge && local.Y <= bounds.Top + edge)
                distance = Math.Abs(local.Z);
        }
        if (distance == null && farSelect && HandRay.Compute(hand, hands.Head) is Ray3 ray)
        {
            menuTarget ??= new FarTarget[1];
            if (menuTarget[0] == null || menuTarget[0].Pose != pose || menuTarget[0].Bounds != bounds)
                menuTarget[0] = new FarTarget(pose, Array.Empty<PokeButton>(), bounds);
            if (FarPointer.HitTest(ray, menuTarget) is FarHit hit) distance = hit.DistanceM;
        }
        if (distance != null || lastPressing) a.Claim(selecting, this, ArbiterPriority, distance ?? 0f, lastPressing);
        else a.Release(selecting, this);
    }

    private void Apply(XrHandMenuProfile value)
    {
        profile = value;
        Rebuild();
    }

    /// <summary>A new engine for the current settings (drops a shown menu and any press in progress).</summary>
    private void Rebuild()
    {
        engine = new HandMenuEngine(palmUp with { DwellMs = profile.DwellMs }, poke, constraint, farSelect: farSelect ? new FarPointerConfig() : null)
        {
            MenuSides = profile.OnlySide is HandSide only ? new HashSet<HandSide> { only } : new HashSet<HandSide> { HandSide.Left, HandSide.Right },
            PinchSuppressM = profile.PinchSuppressM,
        };
    }

    /// <summary>Lays out the backing panel and one button per command (as <see cref="HandMenuLayout"/>).</summary>
    private void Build()
    {
        if (!built)
        {
            built = true;
            Rebuild();
        }
        foreach (XrButton3D b in buttons)
        {
            RemoveChild(b);
            b.QueueFree();
        }
        buttons.Clear();
        int n = Math.Min(commands.Count, HandMenuLayout.MaxButtons);
        float w = HandMenuLayout.Width(n), h = HandMenuLayout.Height(n);
        var mapping = new PanelMapping(w, h, MetresPerDp);
        XrColors c = XrStyle.Theme.Colors;
        if (back == null)
        {
            back = XrPanel.Create(Vector2.One, 0.008f, c.Panel.ToGodot(), c.Edge.ToGodot());
            back.Name = "Back";
            back.BorderWidth = 0.001f;
            back.Position = new Vector3(0, 0, -0.002f);
            AddChild(back);
        }
        back.Size = new Vector2(w * MetresPerDp, h * MetresPerDp);
        IReadOnlyList<RectDp> rects = HandMenuLayout.Buttons(n);
        for (int i = 0; i < n; i++)
        {
            RectM r = mapping.ToLocal(rects[i]);
            float side = Math.Min(r.Right - r.Left, r.Top - r.Bottom);
            var b = new XrButton3D
            {
                Name = $"Button{i}",
                Position = r.Center.ToGodot(),
                Size = new Vector2(r.Right - r.Left, r.Top - r.Bottom),
                TextHeightM = side * 0.2f,
                Command = commands[i],
            };
            AddChild(b);
            buttons.Add(b);
        }
        engine.Reset();
    }
}
