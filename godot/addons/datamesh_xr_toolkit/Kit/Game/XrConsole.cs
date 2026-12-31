// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Kit.Game;

/// <summary>
/// A game's button console: an <see cref="XrButtonGroup"/> whose buttons are slots that change role with the game's
/// state (take off becomes land, reset becomes restart). When a slot takes a new role, or is shown again, it stays
/// hidden for <see cref="SwapArmMs"/>, and any press or hold on it is dropped, so a finger that was tapping the old role does not
/// run the new one. The slots are ordinary <see cref="XrButton3D"/>s, poked or pinched, and a slot with
/// <c>hold</c> must be held down (<see cref="XrButton3D.Hold"/>, 600 ms by default) for an action that is hard to undo.
/// They run the game's own code through <see cref="Ran"/>, not registered actions: the console takes no
/// <c>XrActionRegistry</c>.
/// <para>
/// The slots are the console's direct <see cref="XrButton3D"/> children, in tree order, and those added with
/// <see cref="AddSlot"/>. Lay them out in the console's XY plane, faces toward +Z, as for any button group. Size the
/// buttons by angle: at about 0.5 m, an 11.5 x 5 cm button is about 13 x 6 degrees. Time is
/// <see cref="XrHandSource.Clock"/>. Expected to work on devices, not yet tested on one.
/// </para>
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrConsole : XrButtonGroup
{
    /// <summary>The default slot size, metres.</summary>
    public static readonly Vector2 DefaultSlotSize = new(0.115f, 0.05f);

    private sealed class SlotState
    {
        public required XrButton3D Button;
        public string? Role;
        public bool Visible = true;
        public long ArmAtMs;
    }

    private readonly List<SlotState> slots = new();

    /// <summary>Emitted when a slot runs: its role.</summary>
    [Signal] public delegate void RanEventHandler(string role);

    /// <summary>How long a slot stays hidden after it takes a new role, milliseconds. A starting point to tune on your device.</summary>
    [Export] public long SwapArmMs { get; set; } = 2000;

    /// <summary>The number of slots.</summary>
    public int SlotCount
    {
        get
        {
            CollectSlots();
            return slots.Count;
        }
    }

    /// <summary>Adds a slot: a new button of <paramref name="size"/> (default <see cref="DefaultSlotSize"/>) at <paramref name="position"/> in the console's plane.</summary>
    public XrButton3D AddSlot(Vector3 position, Vector2? size = null)
    {
        var b = new XrButton3D { Name = $"Slot{SlotCount}", Position = position, Size = size ?? DefaultSlotSize };
        AddChild(b);
        CollectSlots();
        return b;
    }

    /// <summary>The button of slot <paramref name="index"/>.</summary>
    public XrButton3D Slot(int index) => State(index).Button;

    /// <summary>The role of slot <paramref name="index"/>, or null before <see cref="SetSlot"/> gave it one.</summary>
    public string? RoleOf(int index) => State(index).Role;

    /// <summary>Whether slot <paramref name="index"/> can be pressed now: shown, and its new role's wait is over.</summary>
    public bool IsArmed(int index)
    {
        SlotState s = State(index);
        return s.Visible && XrHandSource.Clock() >= s.ArmAtMs;
    }

    /// <summary>
    /// Sets slot <paramref name="index"/>: its <paramref name="role"/> (what <see cref="Ran"/> reports), its
    /// <paramref name="text"/> (a translation key or finished text), whether it must be held, and whether it is
    /// shown. A role other than the slot's current one, or a hidden slot shown again, keeps the slot hidden for
    /// <see cref="SwapArmMs"/> and drops any press or hold on it; a slot's first role, and the same role with other
    /// text, apply at once. Call it whenever the game's state changes (calling it every frame with the same values
    /// changes nothing).
    /// </summary>
    public void SetSlot(int index, string role, string text, bool hold, bool visible)
    {
        SlotState s = State(index);
        // A slot that takes a new role, or appears again, waits: a finger may be right where it shows up.
        bool appears = s.Role != null && visible && (s.Role != role || !s.Visible);
        if (appears) s.ArmAtMs = XrHandSource.Clock() + SwapArmMs;
        s.Role = role;
        s.Visible = visible;
        XrButton3D b = s.Button;
        // Only what changed: setting a label's text lays it out again.
        if (b.Command != null) b.Command = null;
        if (b.Text != text) b.Text = text;
        if (b.Hold != hold) b.Hold = hold;
        Show(s);
    }

    /// <inheritdoc />
    public override void _Ready() => CollectSlots();

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        CollectSlots();
        // Shown again before the group updates its buttons, so a slot armed on this frame takes presses on this frame.
        foreach (SlotState s in slots) Show(s);
        base._Process(delta);
    }

    private void Show(SlotState s)
    {
        bool shown = s.Visible && XrHandSource.Clock() >= s.ArmAtMs;
        if (s.Button.Visible != shown) s.Button.Visible = shown;
    }

    private SlotState State(int index)
    {
        CollectSlots();
        if (index < 0 || index >= slots.Count) throw new ArgumentOutOfRangeException(nameof(index), $"the console has {slots.Count} slots");
        return slots[index];
    }

    private void CollectSlots()
    {
        // Rebuilt only when the buttons change: the slots are the direct button children, in tree order.
        if (slots.Count == CountButtons() && (slots.Count == 0 || IsInstanceValid(slots[^1].Button))) return;
        var old = new List<SlotState>(slots);
        slots.Clear();
        for (int i = 0, n = GetChildCount(); i < n; i++)
        {
            if (GetChild(i) is not XrButton3D b) continue;
            SlotState? state = old.Find(x => x.Button == b);
            if (state == null)
            {
                state = new SlotState { Button = b };
                SlotState captured = state;
                b.Pressed += () => OnPressed(captured);
            }
            slots.Add(state);
        }
    }

    private int CountButtons()
    {
        int count = 0;
        for (int i = 0, n = GetChildCount(); i < n; i++)
            if (GetChild(i) is XrButton3D) count++;
        return count;
    }

    private void OnPressed(SlotState s)
    {
        if (s.Role == null || !s.Visible || XrHandSource.Clock() < s.ArmAtMs) return;
        EmitSignal(SignalName.Ran, s.Role);
    }
}
