// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A far ray for one hand: a hand ray (from the index knuckle, away from an estimated shoulder) that selects the
/// buttons of every <see cref="XrButtonGroup"/> from a distance with a pinch, using the core's
/// <see cref="FarPointer"/>. The ray hovers a button; a pinch that starts on it presses it; releasing the pinch on it
/// clicks it once. The nearest hit wins, and a group's <see cref="XrButtonGroup.Bounds"/>, a panel with
/// <see cref="XrPanel.BlocksFarRay"/>, a shown <see cref="XrHandMenu"/> or an object with an
/// <see cref="XrObjectManipulator"/> stops the ray, so targets behind them are not
/// reached. Near input wins: while the hand's fingertip or pinch point is over a panel and within
/// <see cref="NearWinsWithinM"/> of its face, the ray is off and poke or pinch-at-button acts instead.
/// </summary>
/// <remarks>
/// Use one per hand. The ray is hidden while the palm faces the user or up (so the hand-menu hand does not point).
/// The node draws in world space; its own transform is not used. With an <see cref="Arbiter"/> it shares the hand with
/// other engines by priority and distance; it reports <see cref="InputModality.HandRaycast"/> to
/// <see cref="XrInputModality"/> while its ray is on a target.
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrFarPointer : Node3D, IXrArbitrated
{
    private static readonly IReadOnlyList<FarTarget> NoTargets = Array.Empty<FarTarget>();

    /// <summary>The pointers in the tree, for <see cref="XrUiHost"/>'s list scrolling.</summary>
    internal static readonly List<XrFarPointer> All = new();
    private static readonly IReadOnlyList<PokeButton> NoButtons = Array.Empty<PokeButton>();

    private readonly List<FarTarget> targets = new();
    private readonly List<XrButtonGroup?> owners = new();
    private FarPointer pointer = new() { PressSlopDeg = DefaultPressSlopDeg };
    private const float DefaultPressSlopDeg = 1f;
    private FarPointerConfig config = new();
    private MeshInstance3D? beam, cursor;
    private StandardMaterial3D? material;
    private InputArbiter? arbiter;
    private readonly PinchRecognizer wholePinch = new();
    private bool lastPressing;

    /// <summary>Creates the pointer; it updates before button groups so they can draw its result in the same frame.</summary>
    public XrFarPointer() => ProcessPriority = -20;

    /// <summary>The pointing hand.</summary>
    [Export] public HandSide Side { get; set; } = HandSide.Right;

    /// <summary>
    /// Near input wins within this distance of a panel's face, metres (the fingertip or pinch point over the panel, or
    /// within 1 cm of its edges). The default matches the hand menu's "poke wins" distance.
    /// </summary>
    [Export] public float NearWinsWithinM { get; set; } = 0.07f;

    /// <summary>Draw the ray and the cursor.</summary>
    [Export] public bool ShowRay { get; set; } = true;

    /// <summary>How long the ray is drawn when it hits nothing, metres.</summary>
    [Export] public float RayLengthM { get; set; } = 0.6f;

    /// <summary>
    /// How far, as an angle seen from the eye, the ray may slip off the button a pinch pressed and still hold and click
    /// it (<see cref="FarPointer.PressSlopDeg"/>), degrees. Closing a pinch moves the ray a little (docs/android-xr-gotchas.md).
    /// 1 degree is a starting value to tune on a device, not a precision figure; 0 cancels as soon as the ray leaves
    /// the button. Only the button the pinch started on is ever held or clicked.
    /// </summary>
    [Export(PropertyHint.Range, "0,10,0.1")]
    public float PressSlopDeg { get => pointer.PressSlopDeg; set => pointer.PressSlopDeg = value; }

    /// <summary>The ray, pinch and debounce tuning (the core's defaults; tune per device). Setting it resets the pointer and keeps <see cref="PressSlopDeg"/>.</summary>
    public FarPointerConfig Config
    {
        get => config;
        set
        {
            config = value;
            pointer = new FarPointer(value) { PressSlopDeg = pointer.PressSlopDeg };
        }
    }

    /// <summary>
    /// An app-level owner of the hands shared with other engines (other nodes with an <c>Arbiter</c>, or your own
    /// code), or null (the default) for the behaviour without one. When set, the pointer claims its hand while its ray
    /// is on a button group (distance: the hit's), engaged while it presses or while the hand it owns pinches, and
    /// releases it otherwise; a hand another owner has is treated as lost. See <see cref="InputArbiter"/>.
    /// </summary>
    public InputArbiter? Arbiter
    {
        get => arbiter;
        set
        {
            if (value == arbiter) return;
            arbiter?.Release(Side, this);
            arbiter = value;
        }
    }

    /// <summary>The priority of this pointer's claims on <see cref="Arbiter"/> (higher wins). Default 0.</summary>
    [Export] public int ArbiterPriority { get; set; }

    /// <summary>The result of the last update, or null before the first one.</summary>
    public FarPointerResult? Result { get; private set; }

    /// <summary>Whether near input suspended the ray in the last update.</summary>
    public bool NearActive { get; private set; }

    /// <summary>The group under the ray in the last update, or null.</summary>
    public XrButtonGroup? HitGroup { get; private set; }

    /// <inheritdoc />
    public override void _Ready()
    {
        material = new StandardMaterial3D
        {
            ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded,
            Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
            NoDepthTest = false,
        };
        beam = new MeshInstance3D { Name = "Beam", TopLevel = true, Mesh = new BoxMesh { Size = new Vector3(0.002f, 0.002f, 1f) }, MaterialOverride = material, Visible = false };
        cursor = new MeshInstance3D { Name = "Cursor", TopLevel = true, Mesh = new SphereMesh { Radius = 0.005f, Height = 0.01f, RadialSegments = 12, Rings = 6 }, MaterialOverride = material, Visible = false };
        AddChild(beam);
        AddChild(cursor);
        // The nodes keep their meshes: drop the wrappers now.
        beam.Mesh.Dispose();
        cursor.Mesh.Dispose();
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
        pointer.Reset();
        Result = null;
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        CollectTargets();
        HandsFrame hands = XrArbitration.FrameFor(this, XrHandSource.Shared);
        HandFrame? hand = hands.Hand(Side);
        NearActive = NearAny(hand);
        FarPointerResult r = pointer.Update(hand, hands.Head, NearActive ? NoTargets : targets, hands.TimeMs);
        Result = r;
        HitGroup = null;
        bool pressing = false;
        if (!NearActive)
        {
            for (int i = 0; i < owners.Count; i++)
            {
                if (owners[i] is not { } group) continue;
                PokeResult result = r.Targets[i];
                group.Panel.SetFar(Side, result);
                for (int k = 0; k < result.Visuals.Count; k++) pressing |= result.Visuals[k].Phase == PressPhase.Pressed;
            }
            if (r.Hit is FarHit h) HitGroup = owners[h.Target];
        }
        // A pinch that pressed a button is not also a stick.
        if (pressing) XrHandClaims.Claim(Side);
        lastPressing = pressing;
        if (!NearActive && HitGroup != null) XrInputModality.ReportHand(Side, InputModality.HandRaycast);
        Draw(r, pressing);
    }

    void IXrArbitrated.ArbiterTurn(InputArbiter a, HandsFrame hands)
    {
        HandFrame? hand = hands.Hand(Side);
        bool pinching = wholePinch.Update(hand);
        bool engaged = lastPressing || (pinching && Equals(a.Owner(Side), this));
        float? distance = null;
        if (!NearAny(hand) && HandRay.Compute(hand, hands.Head, config.Ray) is Ray3 ray
            && FarPointer.HitTest(ray, targets, config.MaxDistanceM) is FarHit hit && owners[hit.Target] != null)
            distance = hit.DistanceM;
        if (distance != null || engaged) a.Claim(Side, this, ArbiterPriority, distance ?? 0f, engaged);
        else a.Release(Side, this);
    }

    private void CollectTargets() => CollectTargets(targets, owners, Result?.Ray, null);

    /// <summary>
    /// Every far target in the tree: visible button groups first (in <paramref name="owners"/>), then blocking panels,
    /// shown hand menus and manipulated objects other than <paramref name="exclude"/>, as a face where
    /// <paramref name="ray"/> enters them or a target nothing hits (with a null owner).
    /// </summary>
    internal static void CollectTargets(List<FarTarget> targets, List<XrButtonGroup?> owners, Ray3? ray, XrObjectManipulator? exclude)
    {
        targets.Clear();
        owners.Clear();
        foreach (XrButtonGroup g in XrButtonGroup.All)
        {
            if (!g.IsVisibleInTree()) continue;
            g.Prepare();
            Rect2 b = g.Bounds;
            RectM? bounds = b.Size.X > 0 && b.Size.Y > 0 ? new RectM(b.Position.X, b.Position.Y, b.End.X, b.End.Y) : null;
            targets.Add(new FarTarget(g.GlobalTransform.ToXr(), g.Panel.Rects, bounds));
            owners.Add(g);
        }
        foreach (XrPanel p in XrPanel.Blockers)
        {
            if (!p.IsVisibleInTree()) continue;
            Vector2 half = p.Size / 2;
            targets.Add(new FarTarget(p.GlobalTransform.ToXr(), NoButtons, new RectM(-half.X, -half.Y, half.X, half.Y)));
            owners.Add(null);
        }
        foreach (XrHandMenu m in XrHandMenu.All)
        {
            if (m.BlockingBounds is not RectM bounds) continue;
            targets.Add(new FarTarget(m.GlobalTransform.ToXr(), NoButtons, bounds));
            owners.Add(null);
        }
        // Manipulated objects stop the ray too (tested on the last known ray: a box is no flat target). One entry each,
        // hit or not, so the list keeps its length while a ray grazes an object.
        foreach (XrObjectManipulator o in XrObjectManipulator.All)
        {
            if (o == exclude) continue;
            targets.Add(o.FarBlocker(ray));
            owners.Add(null);
        }
    }

    /// <summary>Whether the hand's fingertip or pinch point is over a target and close to its face.</summary>
    private bool NearAny(HandFrame? hand)
    {
        if (HandFrame.Tip(hand) is not Vec3 tip || HandFrame.PinchPoint(hand) is not Vec3 pinch) return false;
        const float edge = 0.01f;
        for (int i = 0; i < targets.Count; i++)
        {
            FarTarget t = targets[i];
            RectM? area = t.Bounds;
            for (int k = 0; k < t.Buttons.Count; k++)
            {
                RectM r = t.Buttons[k].Rect;
                if (float.IsNaN(r.Left)) continue; // a hidden button (ButtonPanel.Hidden)
                area = area is RectM a ? new RectM(Math.Min(a.Left, r.Left), Math.Min(a.Bottom, r.Bottom), Math.Max(a.Right, r.Right), Math.Max(a.Top, r.Top)) : r;
            }
            if (area is not RectM box) continue;
            if (Near(t.Pose.InverseTransformPoint(tip), box, edge) || Near(t.Pose.InverseTransformPoint(pinch), box, edge)) return true;
        }
        return false;
    }

    private bool Near(Vec3 local, RectM box, float edge) =>
        Math.Abs(local.Z) < NearWinsWithinM && local.X >= box.Left - edge && local.X <= box.Right + edge && local.Y >= box.Bottom - edge && local.Y <= box.Top + edge;

    private void Draw(FarPointerResult r, bool pressing)
    {
        if (beam == null || cursor == null || material == null) return;
        if (!ShowRay || NearActive || r.Ray is not Ray3 ray)
        {
            beam.Visible = false;
            cursor.Visible = false;
            return;
        }
        XrColors c = XrStyle.Theme.Colors;
        Color accent = c.Accent.ToGodot();
        material.AlbedoColor = accent with { A = pressing ? 0.95f : r.Hit != null ? 0.75f : 0.4f };
        float length = r.Hit is FarHit h ? h.DistanceM : RayLengthM;
        Vector3 origin = ray.Origin.ToGodot(), dir = ray.Direction.ToGodot();
        Vector3 up = Mathf.Abs(dir.Dot(Vector3.Up)) > 0.99f ? Vector3.Back : Vector3.Up;
        Basis basis = Basis.LookingAt(dir, up) * Basis.FromScale(new Vector3(1, 1, length));
        beam.GlobalTransform = new Transform3D(basis, origin + dir * (length / 2));
        beam.Visible = true;
        cursor.Visible = r.Hit != null;
        if (r.Hit is FarHit hit) cursor.GlobalPosition = hit.Point.ToGodot();
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of what this node made in code while the engine is up (see XrPanel's _Notification).
        if (what == NotificationPredelete) material?.Dispose();
    }
}
