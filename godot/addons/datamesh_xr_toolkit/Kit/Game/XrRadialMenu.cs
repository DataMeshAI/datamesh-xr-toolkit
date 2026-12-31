// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Kit.Game;

/// <summary>One entry of an <see cref="XrRadialMenu"/>: a registered action and its label.</summary>
/// <param name="ActionId">The action, registered in the app's <see cref="XrActionRegistry"/>.</param>
/// <param name="Label">What the entry says.</param>
public sealed record RadialEntry(string ActionId, string Label);

/// <summary>
/// A ring of buttons around a point, each entry an <see cref="XrAction"/> of the app's registry, run through the
/// registry (<see cref="XrActionRegistry.ToCommand"/>). Hands poke or pinch an entry; a controller points its stick at
/// one (<see cref="Point"/>) and presses the trigger (<see cref="Trigger"/>). The menu runs entries on one press, so it
/// takes only actions that need no confirmation: <see cref="Setup"/> refuses an action registered as, or raised by the
/// rule profile to, <c>CONFIRM</c> or <c>HOLD</c>. Consequential actions belong where the toolkit confirms them, such
/// as a UI description shown by <see cref="XrUiHost"/>. The menu closes after it runs an entry.
/// <para>
/// The app decides when it opens (<see cref="Open"/>): the godot-arcade example opens it beside the left palm turned up
/// (on headsets whose system gesture starts the same way, follow <see cref="XrHandMenuProfile"/>'s limits) or on the
/// left controller's Y button. Expected to work on devices, not yet tested on one.
/// </para>
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrRadialMenu : Node3D
{
    /// <summary>Ring radius, metres.</summary>
    public const float RadiusM = 0.1f;

    /// <summary>How far the stick must be pushed to point at an entry.</summary>
    public const float StickDeadZone = 0.5f;

    private readonly List<(RadialEntry Entry, XrButton3D Button)> items = new();
    private bool triggerWasDown;

    /// <summary>Emitted when an entry ran.</summary>
    [Signal] public delegate void RanEventHandler(string actionId);

    /// <summary>Whether the menu is open.</summary>
    public bool IsOpen => Visible;

    /// <summary>The entry the stick points at, or -1.</summary>
    public int Highlighted { get; private set; } = -1;

    /// <summary>The entries' buttons, in entry order (entry 0 at the top, then clockwise).</summary>
    public IReadOnlyList<XrButton3D> Buttons => items.ConvertAll(i => i.Button);

    /// <summary>The entries, in order.</summary>
    public IReadOnlyList<RadialEntry> Entries => items.ConvertAll(i => i.Entry);

    /// <summary>
    /// Builds the ring. Each entry's action must be registered and need no confirmation under
    /// <paramref name="limits"/> (<see cref="LayoutLimits.ConfirmationFor"/>).
    /// </summary>
    /// <exception cref="ArgumentException">An action is not registered, or needs a confirmation.</exception>
    public void Setup(XrActionRegistry registry, LayoutLimits? limits, IReadOnlyList<RadialEntry> entries)
    {
        var commands = new List<XrCommand>(entries.Count);
        foreach (RadialEntry e in entries)
        {
            XrUiConfirm registered = registry.ConsequenceOf(e.ActionId)
                ?? throw new ArgumentException($"radial menu: action \"{e.ActionId}\" is not registered");
            XrUiConfirm needed = limits?.ConfirmationFor(registered, null) ?? registered;
            if (needed != XrUiConfirm.None)
                throw new ArgumentException($"radial menu: action \"{e.ActionId}\" needs {needed}; a radial menu runs entries on one press");
            commands.Add(registry.ToCommand(e.ActionId, e.Label));
        }
        foreach (var i in items) i.Button.QueueFree();
        items.Clear();
        for (int k = 0; k < entries.Count; k++)
        {
            string id = entries[k].ActionId;
            var b = new XrButton3D { Name = $"Entry{k}", Size = new Vector2(0.075f, 0.04f), Position = Slot(k, entries.Count), Command = commands[k] };
            b.Pressed += () => Done(id);
            AddChild(b);
            items.Add((entries[k], b));
        }
        Close();
    }

    /// <summary>Opens the ring at <paramref name="centre"/>, facing <paramref name="eye"/>.</summary>
    public void Open(Vector3 centre, Vector3 eye)
    {
        Vector3 toEye = eye - centre;
        GlobalTransform = new Transform3D(Basis.Identity, centre);
        if (toEye.LengthSquared() > 1e-6f) LookAt(centre - toEye, Vector3.Up);
        Visible = true;
        Highlighted = -1;
        Paint();
    }

    /// <summary>Closes the ring.</summary>
    public void Close()
    {
        Visible = false;
        Highlighted = -1;
        Paint();
    }

    /// <summary>
    /// The entry a stick direction points at (x right, y up), or -1 inside the dead zone: entry 0 at the top, then
    /// clockwise, each covering an equal sector.
    /// </summary>
    public static int EntryAt(Vector2 stick, int count)
    {
        if (count == 0 || stick.Length() < StickDeadZone) return -1;
        float clockwiseFromUp = Mathf.PosMod(Mathf.Atan2(stick.X, stick.Y), Mathf.Tau);
        return (int)Mathf.PosMod(Mathf.Round(clockwiseFromUp / (Mathf.Tau / count)), count);
    }

    /// <summary>A controller's stick: highlights the entry it points at, if the menu is open.</summary>
    public void Point(Vector2 stick)
    {
        if (!IsOpen) return;
        int now = EntryAt(stick, items.Count);
        if (now == Highlighted) return;
        Highlighted = now;
        Paint();
    }

    /// <summary>A controller's trigger: a pull runs the highlighted entry.</summary>
    public void Trigger(bool down)
    {
        bool pulled = down && !triggerWasDown;
        triggerWasDown = down;
        if (!pulled || !IsOpen || Highlighted < 0) return;
        var item = items[Highlighted];
        item.Button.Command?.Run();
        Done(item.Entry.ActionId);
    }

    private void Done(string id)
    {
        EmitSignal(SignalName.Ran, id);
        Close();
    }

    private void Paint()
    {
        for (int k = 0; k < items.Count; k++) items[k].Button.Scale = k == Highlighted ? new Vector3(1.15f, 1.15f, 1f) : Vector3.One;
    }

    private static Vector3 Slot(int k, int count)
    {
        float a = Mathf.Tau * k / count;
        return new Vector3(Mathf.Sin(a) * RadiusM, Mathf.Cos(a) * RadiusM, 0);
    }
}
