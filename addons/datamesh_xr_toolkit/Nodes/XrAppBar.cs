// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers.Manipulation;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// An object's app bar: a row of <see cref="XrButton3D"/>s on a plate, laid out by <see cref="XrAppBarLayout"/> and
/// placed just under an <see cref="XrObjectManipulator"/>'s object by <see cref="AppBarPlacement"/> (on the side facing
/// the user, turned toward them about the vertical axis). The first button is Adjust while not
/// <see cref="Adjusting"/> and Done while adjusting; the second, when <see cref="Removable"/>, is Remove. Adjust shows
/// the manipulator's <see cref="XrBoundsControl"/>, Done hides it, Remove only emits <c>RemovePressed</c> (remove the
/// object yourself).
/// </summary>
/// <remarks>
/// The labels are the app's (<see cref="AdjustText"/>, <see cref="DoneText"/>, <see cref="RemoveText"/>): the add-on
/// has no user-visible strings. Put the bar under the manipulator (or set <see cref="Manipulator"/>); it places itself
/// in world space (top level) after each manipulator update, so keep it unscaled like any button group. Its plate is
/// its <see cref="XrButtonGroup.Bounds"/>, so far rays stop there instead of reaching the object behind it.
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrAppBar : XrButtonGroup
{
    /// <summary>Emitted when Adjust is pressed (after the bounds control is shown).</summary>
    [Signal] public delegate void AdjustPressedEventHandler();

    /// <summary>Emitted when Done is pressed (after the bounds control is hidden).</summary>
    [Signal] public delegate void DonePressedEventHandler();

    /// <summary>Emitted when Remove is pressed.</summary>
    [Signal] public delegate void RemovePressedEventHandler();

    private XrObjectManipulator? attached;
    private XrPanel? plate;
    private XrButton3D? adjust, remove;
    private string adjustText = "", doneText = "", removeText = "";
    private bool adjusting, removable = true;
    private float metresPerDp = 0.5f * XrHandMenu.CardMetresPerDp, textHeightM = 0.006f;

    /// <summary>The manipulator whose object the bar sits under, or null (the default) for the nearest ancestor manipulator.</summary>
    [Export] public XrObjectManipulator? Manipulator { get; set; }

    /// <summary>The first button's label while not adjusting.</summary>
    [Export] public string AdjustText { get => adjustText; set { adjustText = value; Relabel(); } }

    /// <summary>The first button's label while adjusting.</summary>
    [Export] public string DoneText { get => doneText; set { doneText = value; Relabel(); } }

    /// <summary>The Remove button's label.</summary>
    [Export] public string RemoveText { get => removeText; set { removeText = value; Relabel(); } }

    /// <summary>Whether the bar shows a Remove button.</summary>
    [Export] public bool Removable { get => removable; set { removable = value; Layout(); } }

    /// <summary>
    /// The bar's scale: metres per layout dp. The default, half a card's 0.868 mm, gives buttons of about 31 mm (the
    /// Kotlin sample's scale). Tune on your device.
    /// </summary>
    [Export] public float MetresPerDp { get => metresPerDp; set { metresPerDp = value; Layout(); } }

    /// <summary>Label height, metres.</summary>
    [Export] public float TextHeightM { get => textHeightM; set { textHeightM = value; Layout(); } }

    /// <summary>
    /// The gap between the bottom of the object's bounds and the top of the plate, metres. Keep it wider than the
    /// manipulator's near-grab distance so a pinch at the bar never reaches the object.
    /// </summary>
    [Export] public float GapM { get; set; } = 0.04f;

    /// <summary>
    /// Whether the object is being adjusted: the first button shows <see cref="DoneText"/> and the manipulator's bounds
    /// control is visible. Setting it does not emit a signal.
    /// </summary>
    public bool Adjusting
    {
        get => adjusting;
        set
        {
            adjusting = value;
            if (attached?.BoundsControl is { } b) b.Visible = value;
            Relabel();
        }
    }

    /// <summary>The Adjust / Done button.</summary>
    public XrButton3D? AdjustButton => adjust;

    /// <summary>The Remove button (hidden when not <see cref="Removable"/>).</summary>
    public XrButton3D? RemoveButton => remove;

    /// <summary>The plate behind the buttons.</summary>
    public XrPanel? Plate => plate;

    /// <inheritdoc />
    public override void _EnterTree()
    {
        base._EnterTree();
        attached = Manipulator ?? FindManipulator();
        attached?.Attach(this);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        attached?.Detach(this);
        attached = null;
        base._ExitTree();
    }

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        XrColors c = XrStyle.Theme.Colors;
        plate = XrPanel.Create(Vector2.One, 0.008f, c.Panel.ToGodot(), c.Edge.ToGodot());
        plate.Name = "Plate";
        plate.Position = new Vector3(0, 0, -0.002f);
        AddChild(plate);
        adjust = new XrButton3D { Name = "Adjust" };
        remove = new XrButton3D { Name = "Remove" };
        AddChild(adjust);
        AddChild(remove);
        adjust.Pressed += OnAdjust;
        remove.Pressed += () => EmitSignal(SignalName.RemovePressed);
        Layout();
        // Not adjusting at first: the handles stay hidden until Adjust.
        Adjusting = false;
    }

    /// <summary>Called by the manipulator after each update: just under <paramref name="box"/>, facing <paramref name="eye"/>.</summary>
    internal void Place(OrientedBox box, Vec3 eye)
    {
        float halfHeight = XrAppBarLayout.HeightDp * metresPerDp / 2;
        GlobalTransform = AppBarPlacement.Pose(box, eye, GapM + halfHeight).ToGodot();
    }

    private void OnAdjust()
    {
        bool done = adjusting;
        Adjusting = !adjusting;
        EmitSignal(done ? SignalName.DonePressed : SignalName.AdjustPressed);
    }

    private void Relabel()
    {
        if (adjust != null) adjust.Text = adjusting ? doneText : adjustText;
        if (remove != null) remove.Text = removeText;
    }

    private void Layout()
    {
        if (plate == null || adjust == null || remove == null) return;
        int count = XrAppBarLayout.Count(removable);
        float width = XrAppBarLayout.WidthDp(count), height = XrAppBarLayout.HeightDp, k = metresPerDp;
        IReadOnlyList<RectDp> rects = XrAppBarLayout.Rects(count);
        XrButton3D[] buttons = { adjust, remove };
        for (int i = 0; i < buttons.Length; i++)
        {
            XrButton3D b = buttons[i];
            b.Visible = i < count;
            if (i >= count) continue;
            RectDp r = rects[i];
            // dp with a top-left origin and y down, to metres about the plate's centre with y up.
            b.Position = new Vector3(((r.Left + r.Right) / 2 - width / 2) * k, (height / 2 - (r.Top + r.Bottom) / 2) * k, 0);
            b.Size = new Vector2((r.Right - r.Left) * k, (r.Bottom - r.Top) * k);
            b.TextHeightM = textHeightM;
        }
        plate.Size = new Vector2(width * k, height * k);
        Bounds = new Rect2(-width * k / 2, -height * k / 2, width * k, height * k);
        Relabel();
    }

    private XrObjectManipulator? FindManipulator()
    {
        for (Node? n = GetParent(); n != null; n = n.GetParent())
            if (n is XrObjectManipulator m) return m;
        return null;
    }
}
