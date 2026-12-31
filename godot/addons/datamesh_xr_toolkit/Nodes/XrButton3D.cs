// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Commands;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A spatial button pressed by poking it with the index fingertip (in from the front, through the face; released by
/// pulling back) or by pinching at it (the pinch must start at the button or within the aim grace after it was aimed
/// at; the click fires when the pinch ends). With <see cref="Hold"/>, it must be held down for <see cref="HoldMs"/>
/// and fires once, while a progress fill sweeps across the face; a shorter press does nothing. Its face lies in the
/// node's XY plane, facing +Z. Put sibling buttons under one <see cref="XrButtonGroup"/> (also needed for an
/// <see cref="XrFarPointer"/> to reach them). Buttons inside an <see cref="XrHandMenu"/> are driven by the menu.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrButton3D : Node3D
{
    /// <summary>Emitted when the button activates: on release after a press, or when a hold completes.</summary>
    [Signal] public delegate void PressedEventHandler();

    private readonly HoldToConfirm hold = new();
    private ButtonPanel? own;
    private XrButtonGroup? group;
    private XrPanel? face;
    private XrLabel? label;
    private AudioStreamPlayer3D? player;
    private string text = "";
    private Vector2 size = new(0.11f, 0.05f);
    private float textHeightM = 0.014f;
    private bool down, hovered, paintedFocus;
    private float unfocusedBorder = 0.001f;

    /// <summary>The label: a translation key or finished text.</summary>
    [Export] public string Text { get => text; set { text = value; if (label != null) label.Content = value; } }

    /// <summary>Face size, metres.</summary>
    [Export] public Vector2 Size { get => size; set { size = value; Layout(); } }

    /// <summary>Label height, metres; longer labels shrink to the face width.</summary>
    [Export] public float TextHeightM { get => textHeightM; set { textHeightM = value; Layout(); } }

    /// <summary>Whether the button reacts. A disabled button is dimmed and drops any press in progress.</summary>
    [Export] public bool Enabled { get; set; } = true;

    /// <summary>Require holding the button down for <see cref="HoldMs"/> (for actions that are hard to undo).</summary>
    [Export] public bool Hold { get; set; }

    /// <summary>How long a hold must last, milliseconds.</summary>
    [Export] public long HoldMs { get => hold.Config.HoldMs; set => hold.Config = new HoldConfig(value); }

    /// <summary>Play the synthesised press, release and confirm cues.</summary>
    [Export] public bool Sounds { get; set; } = true;

    /// <summary>Also play a cue when a finger or pinch starts hovering (some apps find it busy).</summary>
    [Export] public bool HoverSound { get; set; }

    /// <summary>Cue volume, 0..1.</summary>
    [Export(PropertyHint.Range, "0,1")] public float Volume { get; set; } = 0.5f;

    /// <summary>An optional command: its label and enabled state show on the button, and activating runs it.</summary>
    public XrCommand? Command
    {
        get => command;
        set
        {
            command = value;
            if (value == null) return;
            Text = value.Label;
            Enabled = value.Enabled;
        }
    }

    private XrCommand? command;

    /// <summary>The button's state, as the toolkit's other controls report it (hold progress is the selectedness).</summary>
    public InteractionState State { get; private set; } = InteractionState.Idle;

    /// <summary>The hold progress, 0..1 (0 when not holding).</summary>
    public float Progress { get; private set; }

    /// <summary>Whether a finger or pinch holds the button down right now.</summary>
    public bool IsDown => down;

    /// <summary>The face panel.</summary>
    public XrPanel Face => face ??= CreateFace();

    /// <summary>The label node.</summary>
    public XrLabel Label => label ??= CreateLabel();

    /// <summary>
    /// Ignores presses without looking disabled: set by <see cref="XrUiHost"/> while a new view's controls wait for the
    /// hands to let go.
    /// </summary>
    internal bool Locked { get; set; }

    /// <summary>Whether a finger or pinch holds the button down, even while it is <see cref="Locked"/> or disabled.</summary>
    internal bool RawDown { get; private set; }

    /// <summary>
    /// Ignores presses without looking disabled, like <see cref="Locked"/> but separate from it: set by
    /// <see cref="XrUiHost"/> while a pinch scrolls the list the button is in.
    /// </summary>
    internal bool Suppressed { get; set; }

    /// <summary>Whether the button has the key focus (<see cref="XrUiHost"/>'s focus navigation): drawn with a full accent border.</summary>
    internal bool Focused { get; set; }

    /// <summary>Whether the confirm key is held on the button: it holds the button down like a finger, for <see cref="Hold"/>.</summary>
    internal bool KeyHeld { get; set; }

    /// <summary>Whether the last activation came from the confirm key (a key hold, or <see cref="ActivateByKey"/>), not a hand.</summary>
    internal bool ActivatedByKey { get; private set; }

    /// <summary>The group driving this button, or null when it drives itself.</summary>
    public XrButtonGroup? Group => group;

    /// <inheritdoc />
    public override void _EnterTree()
    {
        group = null;
        bool driven = false;
        for (Node? n = GetParent(); n != null; n = n.GetParent())
        {
            if (n is XrButtonGroup g) { group = g; break; }
            // A hand menu drives its own buttons (poke from its engine), so they must not also drive themselves.
            if (n is XrHandMenu) { driven = true; break; }
        }
        own = group == null && !driven ? new ButtonPanel { Buttons = { this } } : null;
        // A lone button updates with groups, before sticks, so it can claim the hand.
        ProcessPriority = -10;
    }

    /// <inheritdoc />
    public override void _Ready()
    {
        _ = Face;
        _ = Label;
        player = new AudioStreamPlayer3D { Name = "Cue" };
        AddChild(player);
        Layout();
        Paint(PressVisual.Idle);
    }

    /// <inheritdoc />
    public override void _Process(double delta) => own?.Step(this, XrHandSource.Shared);

    /// <summary>Called by the group each frame with this button's merged visual and events.</summary>
    internal void Apply(PressVisual visual, bool isDown, bool clicked, HandSide side, long timeMs)
    {
        RawDown = isDown;
        bool usable = Enabled && !Locked && !Suppressed && IsVisibleInTree();
        if (!usable) { visual = PressVisual.Idle; isDown = false; clicked = false; }
        // The confirm key holds the button down like a finger; a key hold that fires is the key's.
        bool byKey = usable && KeyHeld && !isDown;
        if (usable && KeyHeld) isDown = true;
        bool fired = false;
        if (Hold)
        {
            HoldState h = hold.Update(isDown, timeMs);
            Progress = h.Progress;
            fired = h.Fired;
        }
        else
        {
            Progress = 0;
        }
        if (isDown && !down) Cue(XrCue.Press);
        if (!isDown && down) Cue(XrCue.Release);
        bool nowHovered = visual.Phase != PressPhase.Idle;
        if (nowHovered && !hovered && !isDown && HoverSound) Cue(XrCue.Hover);
        down = isDown;
        hovered = nowHovered;
        var interactor = new Interactor(InteractorKind.Poke, side);
        State = visual.ToInteractionState(interactor) with { Disabled = !Enabled, Selectedness = Hold ? Progress : visual.Depth };
        Paint(visual);
        if (fired)
        {
            Cue(XrCue.Confirm);
            Activate(byKey);
        }
        else if (clicked && !Hold)
        {
            Activate(false);
        }
    }

    /// <summary>
    /// A press of the confirm key released on the focused button: activates it as a click would, unless it is
    /// disabled, locked, needs a hold or is hidden. Returns whether it activated.
    /// </summary>
    internal bool ActivateByKey()
    {
        if (!Enabled || Locked || Suppressed || Hold || !IsVisibleInTree()) return false;
        Cue(XrCue.Release);
        Activate(true);
        return true;
    }

    private void Activate(bool byKey)
    {
        ActivatedByKey = byKey;
        command?.Run();
        EmitSignal(SignalName.Pressed);
    }

    private void Cue(XrCue cue)
    {
        if (!Sounds || player == null || !player.IsInsideTree()) return;
        player.Stream = XrSynth.CueStream(cue);
        player.VolumeDb = Mathf.LinearToDb(Mathf.Clamp(Volume, 0.0001f, 1));
        player.Play();
    }

    private void Paint(PressVisual visual)
    {
        XrTheme theme = XrStyle.Theme;
        XrColors c = theme.Colors;
        float alpha = Enabled ? 1 : theme.DisabledAlpha;
        Color Dim(Color k) => new(k.R, k.G, k.B, k.A * alpha);
        XrPanel f = Face;
        f.Fill = Dim(down && !Hold ? c.PressedFill.ToGodot() : c.Panel.ToGodot());
        // The border lights up as a finger or pinch comes near.
        // Key focus draws the full accent border, wider.
        f.Border = Dim(Focused ? c.Accent.ToGodot() : c.Edge.ToGodot().Lerp(c.Accent.ToGodot(), visual.Phase == PressPhase.Idle ? 0 : 0.35f + 0.65f * visual.Proximity));
        if (Focused != paintedFocus)
        {
            // Only on a change, so a width set elsewhere is kept: wider while focused, then back.
            if (Focused) unfocusedBorder = f.BorderWidth;
            f.BorderWidth = Focused ? Mathf.Max(0.0025f, unfocusedBorder * 2.5f) : unfocusedBorder;
            paintedFocus = Focused;
        }
        f.ProgressColor = c.Accent.ToGodot() with { A = 0.45f * alpha };
        f.Progress = Progress;
        f.Mirror = XrText.IsRightToLeft(Label.EffectiveLocale);
        // The face sinks a little while pressed.
        f.Position = new Vector3(0, 0, -0.004f * visual.Depth);
        Label.Modulate = Dim(c.TextHi.ToGodot());
    }

    private void Layout()
    {
        if (face != null) face.Size = size;
        if (label != null)
        {
            label.TextHeightM = textHeightM;
            label.MaxWidthM = size.X - 0.014f;
        }
    }

    private XrPanel CreateFace()
    {
        var p = XrPanel.Create(size, 0.01f, Colors.Black, Colors.White);
        p.Name = "Face";
        p.BorderWidth = 0.001f;
        AddChild(p);
        return p;
    }

    private XrLabel CreateLabel()
    {
        var l = XrLabel.Create(textHeightM, Colors.White, size.X - 0.014f);
        l.Name = "Label";
        l.Position = new Vector3(0, 0, 0.001f);
        l.Content = text;
        AddChild(l);
        return l;
    }
}
