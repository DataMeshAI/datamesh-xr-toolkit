// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The panel a row of <see cref="XrButton3D"/>s sits on: one poke-or-pinch state machine per hand for all of them, so
/// a pinch between two neighbours presses one button, never both. Its local frame is the panel's: buttons lie in its
/// XY plane, their faces toward +Z (the user). A button without a group ancestor acts as its own one-button group.
/// Keep the group unscaled; size buttons with <see cref="XrButton3D.Size"/>. An <see cref="XrFarPointer"/> selects a
/// group's buttons from a distance; give the group <see cref="Bounds"/> so the panel behind the buttons stops the ray.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrButtonGroup : Node3D
{
    /// <summary>The groups in the tree, for far pointers.</summary>
    internal static readonly List<XrButtonGroup> All = new();

    private readonly ButtonPanel panel = new();

    /// <summary>Creates the group; buttons update before sticks so they can claim the hand.</summary>
    public XrButtonGroup() => ProcessPriority = -10;

    /// <summary>Poke thresholds (the core's defaults; tune per device).</summary>
    public PokeConfig Poke { get => panel.Poke; set => panel.Poke = value; }

    /// <summary>Pinch-at-button thresholds (the core's defaults; tune per device).</summary>
    public NearPinchConfig NearPinch { get => panel.NearPinch; set => panel.NearPinch = value; }

    /// <summary>
    /// The panel's face in the group's XY plane, metres (for example the backing card the buttons sit on), or an empty
    /// rectangle (the default) for none. A far ray that hits the face between buttons stops there instead of reaching
    /// targets behind it.
    /// </summary>
    [Export] public Rect2 Bounds { get; set; }

    /// <summary>The buttons this group drives, in tree order.</summary>
    public IReadOnlyList<XrButton3D> Buttons => panel.Buttons;

    internal ButtonPanel Panel => panel;

    /// <inheritdoc />
    public override void _EnterTree() => All.Add(this);

    /// <inheritdoc />
    public override void _ExitTree() => All.Remove(this);

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        Prepare();
        panel.Step(this, XrHandSource.Shared);
    }

    /// <summary>Collects the buttons and their rectangles once per process frame (far pointers call it first).</summary>
    internal void Prepare()
    {
        if (!panel.NeedsPrepare) return;
        panel.Buttons.Clear();
        Collect(this);
        panel.Prepare(this);
    }

    private void Collect(Node node)
    {
        for (int i = 0, n = node.GetChildCount(); i < n; i++)
        {
            Node child = node.GetChild(i);
            if (child is XrButtonGroup or XrHandMenu) continue;
            if (child is XrButton3D b) panel.Buttons.Add(b);
            Collect(child);
        }
    }
}

/// <summary>
/// The shared logic of a group: feeds both hands to a <see cref="PokeOrPinchButtons"/> each, merges what far pointers
/// reported for this frame and updates the buttons.
/// </summary>
internal sealed class ButtonPanel
{
    private PokeOrPinchButtons left = new(), right = new();
    private PokeConfig poke = new();
    private NearPinchConfig nearPinch = new();
    private readonly List<PokeButton> rects = new();
    private ulong preparedFrame = ulong.MaxValue;
    private readonly PokeResult?[] far = new PokeResult?[2];
    private readonly ulong[] farFrame = { ulong.MaxValue, ulong.MaxValue };

    /// <summary>The rectangle of a hidden button: NaN, so it contains no point (and compares equal to itself, so the layout stays the same).</summary>
    internal static readonly RectM Hidden = new(float.NaN, float.NaN, float.NaN, float.NaN);

    /// <summary>The buttons' rectangles in the panel's frame, as of the last <see cref="Prepare"/>.</summary>
    public IReadOnlyList<PokeButton> Rects => rects;

    /// <summary>Whether <see cref="Prepare"/> has not run in this process frame yet.</summary>
    public bool NeedsPrepare => preparedFrame != Engine.GetProcessFrames();

    public readonly List<XrButton3D> Buttons = new();

    public PokeConfig Poke { get => poke; set { poke = value; Rebuild(); } }

    public NearPinchConfig NearPinch { get => nearPinch; set { nearPinch = value; Rebuild(); } }

    private void Rebuild()
    {
        left = new PokeOrPinchButtons(poke, nearPinch);
        right = new PokeOrPinchButtons(poke, nearPinch);
    }

    /// <summary>
    /// Builds the buttons' rectangles in <paramref name="frame"/>'s local frame. The positions come from the local
    /// transforms between each button and the frame, not from global transforms, so a moving panel gives exactly the
    /// same rectangles every frame (a changed layout would cancel a far press).
    /// </summary>
    public void Prepare(Node3D frame)
    {
        preparedFrame = Engine.GetProcessFrames();
        rects.Clear();
        foreach (XrButton3D b in Buttons)
        {
            Vector3 c = Vector3.Zero;
            Node3D? n = b;
            for (; n != null && n != frame && !n.TopLevel; n = n.GetParent() as Node3D) c = n.Transform * c;
            // A non-3D or top-level node between them: fall back to global transforms.
            if (n != frame) c = frame.GlobalTransform.AffineInverse() * b.GlobalPosition;
            Vector2 half = b.Size / 2;
            // A hidden button (for example a list item scrolled out of its box) takes no hits: its rectangle contains
            // no point, so it neither presses nor stops a ray meant for a control drawn where it would be.
            if (!b.IsVisibleInTree()) { rects.Add(new PokeButton(Hidden, false)); continue; }
            rects.Add(new PokeButton(new RectM(c.X - half.X, c.Y - half.Y, c.X + half.X, c.Y + half.Y), b.Enabled));
        }
    }

    /// <summary>A far pointer's result for this panel's buttons in the current process frame.</summary>
    public void SetFar(HandSide side, PokeResult result)
    {
        far[(int)side] = result;
        farFrame[(int)side] = Engine.GetProcessFrames();
    }

    public void Step(Node3D frame, HandsFrame hands)
    {
        if (NeedsPrepare) Prepare(frame);
        Pose3 pose = frame.GlobalTransform.ToXr();
        PokeOrPinchResult l = left.Update(hands.Left, pose, rects, hands.TimeMs);
        PokeOrPinchResult r = right.Update(hands.Right, pose, rects, hands.TimeMs);
        if (l.Pressed != null) XrHandClaims.Claim(HandSide.Left);
        if (r.Pressed != null) XrHandClaims.Claim(HandSide.Right);
        if (XrInputModality.Instance != null)
        {
            if (Hovering(l.Visuals)) XrInputModality.ReportHand(HandSide.Left, InputModality.HandPoke);
            if (Hovering(r.Visuals)) XrInputModality.ReportHand(HandSide.Right, InputModality.HandPoke);
        }
        ulong now = Engine.GetProcessFrames();
        PokeResult? fl = farFrame[0] == now ? far[0] : null, fr = farFrame[1] == now ? far[1] : null;
        if (fl != null && fl.Visuals.Count != Buttons.Count) fl = null;
        if (fr != null && fr.Visuals.Count != Buttons.Count) fr = null;
        for (int i = 0; i < Buttons.Count; i++)
        {
            PressVisual v = Strongest(l.Visuals[i], r.Visuals[i]);
            bool leftDown = l.Pressed == i, rightDown = r.Pressed == i, clicked = l.Clicked == i || r.Clicked == i;
            if (fl != null)
            {
                v = Strongest(v, fl.Visuals[i]);
                leftDown |= fl.Visuals[i].Phase == PressPhase.Pressed;
                clicked |= fl.Clicked == i;
            }
            if (fr != null)
            {
                v = Strongest(v, fr.Visuals[i]);
                rightDown |= fr.Visuals[i].Phase == PressPhase.Pressed;
                clicked |= fr.Clicked == i;
            }
            Buttons[i].Apply(v, leftDown || rightDown, clicked, leftDown ? HandSide.Left : HandSide.Right, hands.TimeMs);
        }
    }

    private static bool Hovering(IReadOnlyList<PressVisual> visuals)
    {
        for (int i = 0; i < visuals.Count; i++)
            if (visuals[i].Phase != PressPhase.Idle) return true;
        return false;
    }

    internal static PressVisual Strongest(PressVisual a, PressVisual b) =>
        a.Phase != b.Phase ? (a.Phase > b.Phase ? a : b) : (a.Proximity >= b.Proximity ? a : b);
}
