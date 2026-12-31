// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Arcade;

/// <summary>One entry of a <see cref="RadialMenu"/>: a registered action and its label.</summary>
/// <param name="ActionId">The action, registered in the app's <see cref="XrActionRegistry"/>.</param>
/// <param name="Label">What the entry says.</param>
public sealed record RadialEntry(string ActionId, string Label);

/// <summary>
/// A ring of buttons around a point, each entry an <see cref="XrAction"/> of the app's registry. Hands poke or pinch an
/// entry; a controller points its stick at one (<see cref="Point"/>) and presses the trigger (<see cref="Trigger"/>).
/// An entry whose action needs a confirmation (its registered level raised to the rule profile's least,
/// <see cref="LayoutLimits.ConfirmationFor"/>) runs only after hold to confirm, with either input; the others run on a
/// press. The menu closes after it runs an entry.
/// </summary>
public partial class RadialMenu : Node3D
{
    /// <summary>Ring radius, metres.</summary>
    public const float RadiusM = 0.1f;

    /// <summary>How far the stick must be pushed to point at an entry.</summary>
    public const float StickDeadZone = 0.5f;

    private static readonly IReadOnlyDictionary<string, string> NoFields = new Dictionary<string, string>();

    private readonly List<(RadialEntry Entry, XrButton3D Button, XrUiConfirm Confirm)> items = new();
    private readonly HoldToConfirm triggerHold = new();
    private XrActionRegistry? actions;
    private bool triggerWasDown;

    /// <summary>Emitted when an entry ran.</summary>
    [Signal] public delegate void RanEventHandler(string actionId);

    /// <summary>Whether the menu is open.</summary>
    public bool IsOpen => Visible;

    /// <summary>The entry the stick points at, or -1.</summary>
    public int Highlighted { get; private set; } = -1;

    /// <summary>The entries' buttons, in entry order (entry 0 at the top, then clockwise).</summary>
    public IReadOnlyList<XrButton3D> Buttons => items.ConvertAll(i => i.Button);

    /// <summary>The confirmation each entry needs, in entry order.</summary>
    public IReadOnlyList<XrUiConfirm> Confirmations => items.ConvertAll(i => i.Confirm);

    /// <summary>Hold time of the entries that need a confirmation, milliseconds.</summary>
    public long HoldMs { get; set; } = 600;

    /// <summary>Builds the ring. Each entry's action must be registered.</summary>
    public void Setup(XrActionRegistry registry, LayoutLimits? limits, IReadOnlyList<RadialEntry> entries)
    {
        actions = registry;
        foreach (var i in items) i.Button.QueueFree();
        items.Clear();
        for (int k = 0; k < entries.Count; k++)
        {
            RadialEntry e = entries[k];
            XrUiConfirm registered = registry.ConsequenceOf(e.ActionId)
                ?? throw new ArgumentException($"radial menu: action \"{e.ActionId}\" is not registered");
            XrUiConfirm confirm = limits?.ConfirmationFor(registered, null) ?? registered;
            var b = new XrButton3D { Name = $"Entry{k}", Size = new Vector2(0.075f, 0.04f), Position = Slot(k, entries.Count) };
            if (confirm == XrUiConfirm.None)
            {
                b.Command = registry.ToCommand(e.ActionId, e.Label);
                string id = e.ActionId;
                b.Pressed += () => Done(id);
            }
            else
            {
                b.Text = e.Label;
                b.Hold = true;
                b.HoldMs = HoldMs;
                string id = e.ActionId;
                b.Pressed += () => RunConfirmed(id, XrConfirmInput.PointerHold);
            }
            AddChild(b);
            items.Add((e, b, confirm));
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
        triggerHold.Reset();
    }

    /// <summary>Closes the ring.</summary>
    public void Close()
    {
        Visible = false;
        Highlighted = -1;
        triggerHold.Reset();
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
        triggerHold.Reset();
        Paint();
    }

    /// <summary>
    /// A controller's trigger at <paramref name="timeMs"/>: a press runs the highlighted entry, or, when it needs a
    /// confirmation, holding it for <see cref="HoldMs"/> does.
    /// </summary>
    public void Trigger(bool down, long timeMs)
    {
        bool pressed = down && !triggerWasDown;
        triggerWasDown = down;
        if (!IsOpen || Highlighted < 0) return;
        var item = items[Highlighted];
        if (item.Confirm == XrUiConfirm.None)
        {
            if (pressed && item.Button.Command is { } c)
            {
                c.Run();
                Done(item.Entry.ActionId);
            }
            return;
        }
        triggerHold.Config = new HoldConfig(HoldMs);
        if (triggerHold.Update(down, timeMs).Fired) RunConfirmed(item.Entry.ActionId, XrConfirmInput.KeyHold);
    }

    private void RunConfirmed(string id, XrConfirmInput with)
    {
        if (actions?.Get(id) is not { } action) return;
        action.OnInvoke(new XrActionCall(id, null, null, XrUiConfirm.Hold, NoFields, with));
        Done(id);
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
