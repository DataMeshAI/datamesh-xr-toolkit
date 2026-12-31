// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Arcade;

/// <summary>
/// The inventory: a grid of slots, one column per <see cref="BallKind"/> and one row per ball of that kind, showing what
/// is in the <see cref="ArcadeRules"/> bag. One slot has the focus: a controller's stick moves it
/// (<see cref="MoveFocus"/>) and the trigger takes the ball out (<see cref="TakeFocused"/>). A hand pinches a full slot
/// and drags the ball out: released more than <see cref="DragOutM"/> from the grid, the ball leaves the bag where the
/// hand let go (<see cref="ItemOut"/>); released closer, it goes back.
/// </summary>
public partial class Bag : Node3D
{
    /// <summary>Columns: one per kind.</summary>
    public const int Columns = 3;

    /// <summary>Rows: one per ball of a kind.</summary>
    public const int Rows = ArcadeRules.BallsPerKind;

    /// <summary>Slot pitch, metres.</summary>
    public const float SlotM = 0.07f;

    /// <summary>How far from the grid a dragged ball must be let go to leave the bag, metres.</summary>
    public const float DragOutM = 0.1f;

    /// <summary>How close to the grid's plane a pinch must start to pick a slot, metres.</summary>
    public const float GrabDepthM = 0.04f;

    private ArcadeRules rules = null!;
    private readonly List<HandGripTracker> hands = new();
    private readonly XrPanel[] slots = new XrPanel[Columns * Rows];
    private readonly XrPanel[] balls = new XrPanel[Columns * Rows];
    private MeshInstance3D? ghost;
    private HandGripTracker? dragging;
    private BallKind dragKind;
    private readonly Dictionary<HandGripTracker, bool> wasPinching = new();

    /// <summary>Raised when a ball leaves the bag: its kind and where it is, in world space.</summary>
    public event Action<BallKind, Vector3>? ItemOut;

    /// <summary>The focused slot: column + row * <see cref="Columns"/>.</summary>
    public int Focus { get; private set; }

    /// <summary>Whether a hand drags a ball now.</summary>
    public bool Dragging => dragging != null;

    /// <summary>The colour of each kind.</summary>
    public static Color ColorOf(BallKind kind) => kind switch
    {
        BallKind.Red => new Color(0.86f, 0.24f, 0.2f),
        BallKind.Blue => new Color(0.2f, 0.45f, 0.9f),
        _ => new Color(0.95f, 0.75f, 0.2f),
    };

    /// <summary>The kind of a slot's column.</summary>
    public static BallKind KindOf(int slot) => (BallKind)(slot % Columns);

    /// <summary>Builds the grid over <paramref name="game"/>'s bag, dragged by <paramref name="grips"/>.</summary>
    public void Setup(ArcadeRules game, IEnumerable<HandGripTracker> grips)
    {
        rules = game;
        hands.AddRange(grips);
        var back = XrPanel.Create(new Vector2(Columns * SlotM + 0.02f, Rows * SlotM + 0.02f), 0.012f, new Color(0.1f, 0.11f, 0.14f), new Color(0.3f, 0.32f, 0.38f));
        back.Position = new Vector3(0, 0, -0.004f);
        AddChild(back);
        // Panels draw over the scene without a depth test: the order is set here, back, slots, balls.
        back.Material.RenderPriority = -2;
        var sphere = new SphereMesh { Radius = 0.022f, Height = 0.044f };
        for (int i = 0; i < slots.Length; i++)
        {
            slots[i] = XrPanel.Create(new Vector2(SlotM - 0.008f, SlotM - 0.008f), 0.008f, new Color(0.17f, 0.18f, 0.22f), new Color(0.35f, 0.37f, 0.42f));
            slots[i].Position = SlotCentre(i);
            AddChild(slots[i]);
            // Panels draw over the scene (no depth test), so a ball in a slot is a round panel drawn after its slot.
            balls[i] = XrPanel.Create(new Vector2(0.044f, 0.044f), 0.022f, ColorOf(KindOf(i)), ColorOf(KindOf(i)).Lightened(0.4f));
            balls[i].Position = SlotCentre(i) + new Vector3(0, 0, 0.002f);
            AddChild(balls[i]);
            balls[i].Material.RenderPriority = 0;
        }
        ghost = new MeshInstance3D { Mesh = sphere, Visible = false, TopLevel = true };
        AddChild(ghost);
        rules.Changed += Refresh;
        Refresh();
    }

    /// <summary>Whether slot <paramref name="slot"/> holds a ball.</summary>
    public bool Full(int slot) => rules.InBag(KindOf(slot)) > slot / Columns;

    /// <summary>The centre of slot <paramref name="slot"/>, in the bag's space.</summary>
    public static Vector3 SlotCentre(int slot) =>
        new(((slot % Columns) - (Columns - 1) / 2f) * SlotM, ((Rows - 1) / 2f - slot / Columns) * SlotM, 0);

    /// <summary>Moves the focus by whole slots, stopping at the edges.</summary>
    public void MoveFocus(int dx, int dy)
    {
        int c = Math.Clamp(Focus % Columns + dx, 0, Columns - 1), r = Math.Clamp(Focus / Columns + dy, 0, Rows - 1);
        Focus = c + r * Columns;
        Refresh();
    }

    /// <summary>Takes the focused slot's ball out, just above the grid; false when the slot is empty.</summary>
    public bool TakeFocused()
    {
        if (!Visible || !Full(Focus)) return false;
        BallKind kind = KindOf(Focus);
        if (!rules.Take(kind)) return false;
        ItemOut?.Invoke(kind, ToGlobal(new Vector3(SlotCentre(Focus).X, Rows * SlotM / 2 + DragOutM, 0.03f)));
        return true;
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        foreach (HandGripTracker h in hands)
        {
            bool now = h.Pinching && h.PinchPoint != null, was = wasPinching.TryGetValue(h, out bool w) && w;
            wasPinching[h] = now;
            if (!Visible) continue;
            if (now && !was && dragging == null && SlotAt(h.PinchPoint!.Value) is int slot && Full(slot))
            {
                dragging = h;
                dragKind = KindOf(slot);
                Focus = slot;
                ghost!.MaterialOverride = Material(dragKind);
                Refresh();
            }
            if (dragging != h) continue;
            if (now)
            {
                ghost!.Visible = true;
                ghost.GlobalPosition = h.PinchPoint!.Value;
                continue;
            }
            // Released: out of the bag when far enough from the grid, otherwise back in its slot.
            Vector3 at = ghost!.GlobalPosition;
            ghost.Visible = false;
            dragging = null;
            if (DistanceFromGrid(ToLocal(at)) > DragOutM && rules.Take(dragKind)) ItemOut?.Invoke(dragKind, at);
            Refresh();
        }
    }

    private int? SlotAt(Vector3 world)
    {
        Vector3 p = ToLocal(world);
        if (Mathf.Abs(p.Z) > GrabDepthM) return null;
        for (int i = 0; i < slots.Length; i++)
        {
            Vector3 d = p - SlotCentre(i);
            if (Mathf.Abs(d.X) <= SlotM / 2 && Mathf.Abs(d.Y) <= SlotM / 2) return i;
        }
        return null;
    }

    private static float DistanceFromGrid(Vector3 local)
    {
        float hx = Columns * SlotM / 2, hy = Rows * SlotM / 2;
        var outside = new Vector3(Mathf.Max(Mathf.Abs(local.X) - hx, 0), Mathf.Max(Mathf.Abs(local.Y) - hy, 0), local.Z);
        return outside.Length();
    }

    private void Refresh()
    {
        if (rules == null) return;
        for (int i = 0; i < slots.Length; i++)
        {
            bool draggedOut = dragging != null && i == Focus;
            balls[i].Visible = Full(i) && !draggedOut;
            slots[i].Border = i == Focus ? new Color(0.95f, 0.95f, 1f) : new Color(0.35f, 0.37f, 0.42f);
            slots[i].BorderWidth = i == Focus ? 0.004f : 0.0015f;
        }
    }

    private static StandardMaterial3D Material(BallKind kind) => new() { AlbedoColor = ColorOf(kind), Roughness = 0.35f, Metallic = kind == BallKind.Gold ? 0.6f : 0f };
}
