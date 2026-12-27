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
/// Keep the group unscaled; size buttons with <see cref="XrButton3D.Size"/>.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrButtonGroup : Node3D
{
    private readonly ButtonPanel panel = new();

    /// <summary>Creates the group; buttons update before sticks so they can claim the hand.</summary>
    public XrButtonGroup() => ProcessPriority = -10;

    /// <summary>Poke thresholds (the core's defaults; tune per device).</summary>
    public PokeConfig Poke { get => panel.Poke; set => panel.Poke = value; }

    /// <summary>Pinch-at-button thresholds (the core's defaults; tune per device).</summary>
    public NearPinchConfig NearPinch { get => panel.NearPinch; set => panel.NearPinch = value; }

    /// <summary>The buttons this group drives, in tree order.</summary>
    public IReadOnlyList<XrButton3D> Buttons => panel.Buttons;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        panel.Buttons.Clear();
        Collect(this);
        panel.Step(this, XrHandSource.Shared);
    }

    private void Collect(Node node)
    {
        foreach (Node child in node.GetChildren())
        {
            if (child is XrButtonGroup) continue;
            if (child is XrButton3D b) panel.Buttons.Add(b);
            Collect(child);
        }
    }
}

/// <summary>The shared logic of a group: feeds both hands to a <see cref="PokeOrPinchButtons"/> each and updates the buttons.</summary>
internal sealed class ButtonPanel
{
    private PokeOrPinchButtons left = new(), right = new();
    private PokeConfig poke = new();
    private NearPinchConfig nearPinch = new();
    private readonly List<PokeButton> rects = new();

    public readonly List<XrButton3D> Buttons = new();

    public PokeConfig Poke { get => poke; set { poke = value; Rebuild(); } }

    public NearPinchConfig NearPinch { get => nearPinch; set { nearPinch = value; Rebuild(); } }

    private void Rebuild()
    {
        left = new PokeOrPinchButtons(poke, nearPinch);
        right = new PokeOrPinchButtons(poke, nearPinch);
    }

    public void Step(Node3D frame, HandsFrame hands)
    {
        rects.Clear();
        Transform3D inverse = frame.GlobalTransform.AffineInverse();
        foreach (XrButton3D b in Buttons)
        {
            Vector3 c = inverse * b.GlobalPosition;
            Vector2 half = b.Size / 2;
            rects.Add(new PokeButton(new RectM(c.X - half.X, c.Y - half.Y, c.X + half.X, c.Y + half.Y), b.Enabled && b.IsVisibleInTree()));
        }
        Pose3 pose = frame.GlobalTransform.ToXr();
        PokeOrPinchResult l = left.Update(hands.Left, pose, rects, hands.TimeMs);
        PokeOrPinchResult r = right.Update(hands.Right, pose, rects, hands.TimeMs);
        if (l.Pressed != null) XrHandClaims.Claim(HandSide.Left);
        if (r.Pressed != null) XrHandClaims.Claim(HandSide.Right);
        for (int i = 0; i < Buttons.Count; i++)
        {
            Buttons[i].Apply(Strongest(l.Visuals[i], r.Visuals[i]), l.Pressed == i || r.Pressed == i, l.Clicked == i || r.Clicked == i,
                l.Pressed == i ? HandSide.Left : HandSide.Right, hands.TimeMs);
        }
    }

    private static PressVisual Strongest(PressVisual a, PressVisual b) =>
        a.Phase != b.Phase ? (a.Phase > b.Phase ? a : b) : (a.Proximity >= b.Proximity ? a : b);
}
