// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>How a confirmation was given (docs/render.md, "Confirming without a pointer").</summary>
public enum XrConfirmInput
{
    /// <summary>A pointer or a fingertip held the button for the hold time.</summary>
    PointerHold,

    /// <summary>The confirm key (ui_accept) held on the focused button for the hold time.</summary>
    KeyHold,

    /// <summary>The screen reader's two steps (<see cref="XrUiAccessibilityConfirm"/>).</summary>
    Accessibility,

    /// <summary>The button's phrase, then a confirm word.</summary>
    Voice,
}

/// <summary>
/// One action an app offers to UI descriptions. A description names it only by <see cref="Id"/>; the app alone decides
/// what it does and how it must be confirmed (<see cref="Consequence"/>). A description can ask for a stronger
/// confirmation, never a weaker one.
/// </summary>
public sealed class XrAction
{
    private static readonly Regex IdSyntax = new(@"\A[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}\z", RegexOptions.CultureInvariant);

    /// <summary>An action.</summary>
    /// <param name="id">The ID descriptions name it by, for example <c>record.submit</c> (the format's ID syntax).</param>
    /// <param name="consequence"><see cref="XrUiConfirm.None"/> runs on a press or a voice phrase; <see cref="XrUiConfirm.Confirm"/> and <see cref="XrUiConfirm.Hold"/> need a confirmation.</param>
    /// <param name="onInvoke">What it does. Runs on the main thread.</param>
    /// <exception cref="ArgumentException">The ID does not have the format's ID syntax.</exception>
    public XrAction(string id, XrUiConfirm consequence, Action<XrActionCall> onInvoke)
    {
        if (!IdSyntax.IsMatch(id)) throw new ArgumentException($"\"{id}\" is not an action ID: [A-Za-z0-9][A-Za-z0-9._:/-]{{0,127}}");
        Id = id;
        Consequence = consequence;
        OnInvoke = onInvoke;
    }

    /// <summary>
    /// An action with a wearer-facing <paramref name="name"/>, for example <c>"Submit record"</c>: one line, at most 64
    /// characters, in your app's language. A button for an action that needs a confirmation shows the name beside it,
    /// and every confirmation prompt names it instead of the button's label, which the description (a model) writes.
    /// Register a name for every action that needs a confirmation: without one, <c>IndustrialGlasses</c> refuses a view
    /// with its button (<c>V-ACT-004</c>).
    /// </summary>
    /// <param name="id">The ID descriptions name it by.</param>
    /// <param name="consequence">How it must be confirmed.</param>
    /// <param name="name">What the wearer confirms.</param>
    /// <param name="onInvoke">What it does. Runs on the main thread.</param>
    /// <exception cref="ArgumentException">The ID does not have the format's ID syntax, or the name is blank, too long or not one line.</exception>
    public XrAction(string id, XrUiConfirm consequence, string name, Action<XrActionCall> onInvoke) : this(id, consequence, onInvoke)
    {
        if (string.IsNullOrWhiteSpace(name) || name.EnumerateRunes().Count() > MaxName || name.Any(char.IsControl))
            throw new ArgumentException($"action \"{id}\": the name must be one non-blank line of at most {MaxName} characters");
        Name = name;
    }

    private const int MaxName = 64;

    /// <summary>The wearer-facing name the app registered for it, or null: shown beside its button and in its confirmation prompts.</summary>
    public string? Name { get; }

    /// <summary>The ID descriptions name it by.</summary>
    public string Id { get; }

    /// <summary>How it must be confirmed.</summary>
    public XrUiConfirm Consequence { get; }

    /// <summary>
    /// What it does. Only the registry runs it: from a view the host shows, after the confirmation it needs, or from
    /// <see cref="XrActionRegistry.ToCommand"/> for a <see cref="XrUiConfirm.None"/> action. Internal, so app code
    /// cannot run it directly; in a Godot game the add-on compiles into the game's own assembly, where internal does
    /// not stop app code, so do not call it (scripts/check-action-calls.py fails on it in this repository).
    /// </summary>
    internal Action<XrActionCall> OnInvoke { get; }

    /// <inheritdoc/>
    public override string ToString() => Name == null ? $"XrAction({Id}, {Consequence})" : $"XrAction({Id}, {Consequence}, \"{Name}\")";
}

/// <summary>
/// One invocation of an <see cref="XrAction"/>. Only the registry makes one, so its confirmation (<see cref="ConfirmedBy"/>,
/// <see cref="ConfirmedWith"/>) is the one the toolkit saw: it cannot be constructed or copied with other values.
/// </summary>
public sealed class XrActionCall : IEquatable<XrActionCall>
{
    internal XrActionCall(string actionId, string? viewId, bool? on, XrUiConfirm confirmedBy,
        IReadOnlyDictionary<string, string> fields, XrConfirmInput? confirmedWith)
    {
        ActionId = actionId;
        ViewId = viewId;
        On = on;
        ConfirmedBy = confirmedBy;
        Fields = fields;
        ConfirmedWith = confirmedWith;
    }

    /// <summary>The action's ID.</summary>
    public string ActionId { get; }

    /// <summary>The ID of the view it was invoked from, or null.</summary>
    public string? ViewId { get; }

    /// <summary>The new state, for an action invoked by a switch; null otherwise.</summary>
    public bool? On { get; }

    /// <summary>The strength of the confirmation it got, not the input that gave it: <see cref="XrUiConfirm.None"/> for a press or a phrase, <see cref="XrUiConfirm.Hold"/> for every confirmation. Record <see cref="ConfirmedWith"/> for how it was confirmed.</summary>
    public XrUiConfirm ConfirmedBy { get; }

    /// <summary>The view's input fields by name. Empty for now: input fields are kit nodes and fall back to hints.</summary>
    public IReadOnlyDictionary<string, string> Fields { get; }

    /// <summary>How the wearer confirmed it: the input that gave the confirmation (a pointer hold or voice), or null for an action run without one. This is what an audit log should record.</summary>
    public XrConfirmInput? ConfirmedWith { get; }

    /// <inheritdoc/>
    public bool Equals(XrActionCall? other) => other is not null && ActionId == other.ActionId && ViewId == other.ViewId &&
        On == other.On && ConfirmedBy == other.ConfirmedBy && ReferenceEquals(Fields, other.Fields) && ConfirmedWith == other.ConfirmedWith;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => Equals(obj as XrActionCall);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(ActionId, ViewId, On, ConfirmedBy, Fields, ConfirmedWith);

    /// <summary>Whether both are the same call (value equality, as a record compares).</summary>
    public static bool operator ==(XrActionCall? a, XrActionCall? b) => a is null ? b is null : a.Equals(b);

    /// <summary>Whether they are different calls.</summary>
    public static bool operator !=(XrActionCall? a, XrActionCall? b) => !(a == b);

    /// <inheritdoc/>
    public override string ToString() =>
        $"XrActionCall({ActionId}, view={ViewId}, on={On}, confirmedBy={ConfirmedBy}" + (ConfirmedWith is XrConfirmInput w ? $", with={w})" : ")");
}

/// <summary>
/// The app's actions, by ID: the only code a description can run. Registering is thread-safe; every way the renderer
/// runs an action goes through <see cref="Invoke"/>, which refuses a confirmation weaker than the registered one.
/// </summary>
public sealed class XrActionRegistry
{
    private static readonly IReadOnlyDictionary<string, string> NoFields = new Dictionary<string, string>();

    private readonly object gate = new();
    private readonly Dictionary<string, XrAction> actions = new(StringComparer.Ordinal);
    private readonly List<string> order = new();

    /// <summary>Registers <paramref name="action"/>; returns this registry.</summary>
    /// <exception cref="ArgumentException">An action with the same ID is already registered.</exception>
    public XrActionRegistry Register(XrAction action)
    {
        lock (gate)
        {
            if (actions.ContainsKey(action.Id)) throw new ArgumentException($"action \"{action.Id}\" is already registered");
            actions[action.Id] = action;
            order.Add(action.Id);
        }
        return this;
    }

    /// <summary>The action <paramref name="id"/>, or null.</summary>
    public XrAction? Get(string id)
    {
        lock (gate) return actions.TryGetValue(id, out XrAction? a) ? a : null;
    }

    /// <summary>Whether <paramref name="id"/> is registered.</summary>
    public bool Contains(string id)
    {
        lock (gate) return actions.ContainsKey(id);
    }

    /// <summary>The registered IDs, in order.</summary>
    public IReadOnlyList<string> Ids
    {
        get { lock (gate) return order.ToArray(); }
    }

    /// <summary>The registered consequence of <paramref name="id"/>, or null when it is not registered.</summary>
    public XrUiConfirm? ConsequenceOf(string id) => Get(id)?.Consequence;

    /// <summary>The wearer-facing name registered for <paramref name="id"/>, or null when it has none or is not registered.</summary>
    public string? NameOf(string id) => Get(id)?.Name;

    /// <summary>Every registered name, by action ID, for the validator.</summary>
    public IReadOnlyDictionary<string, string> Names
    {
        get { lock (gate) return actions.Where(e => e.Value.Name != null).ToDictionary(e => e.Key, e => e.Value.Name!, StringComparer.Ordinal); }
    }

    /// <summary>Every registered action with its consequence, for the validator.</summary>
    public IReadOnlyDictionary<string, XrUiConfirm> Levels
    {
        get { lock (gate) return actions.ToDictionary(e => e.Key, e => e.Value.Consequence, StringComparer.Ordinal); }
    }

    /// <summary>
    /// A <see cref="Commands.XrCommand"/> that runs of a <see cref="XrUiConfirm.None"/> action, for code that shows commands
    /// itself: refuses an action that needs a confirmation, because a command runs on one press.
    /// </summary>
    /// <exception cref="ArgumentException">The action is not registered, or needs a confirmation.</exception>
    public Commands.XrCommand ToCommand(string id, string label, Commands.CommandStyle style = Commands.CommandStyle.Tonal)
    {
        XrAction action = Get(id) ?? throw new ArgumentException($"action \"{id}\" is not registered");
        if (action.Consequence != XrUiConfirm.None)
            throw new ArgumentException($"action \"{id}\" is registered as {action.Consequence}: it needs a confirmation, so it cannot be a command");
        return new Commands.XrCommand(id, label, () => Invoke(id, null, null, XrUiConfirm.None), Style: style);
    }

    /// <summary>Runs <paramref name="id"/> when <paramref name="confirmedBy"/> satisfies its registered consequence; returns whether it ran.</summary>
    internal bool Invoke(string id, string? viewId, bool? on, XrUiConfirm confirmedBy, XrConfirmInput? with = null)
    {
        XrAction? action = Get(id);
        if (action == null || !Satisfies(confirmedBy, action.Consequence)) return false;
        action.OnInvoke(new XrActionCall(id, viewId, on, confirmedBy, NoFields, with));
        return true;
    }

    internal static bool Satisfies(XrUiConfirm given, XrUiConfirm required) => required switch
    {
        XrUiConfirm.None => true,
        XrUiConfirm.Confirm => given is XrUiConfirm.Confirm or XrUiConfirm.Hold,
        _ => given == XrUiConfirm.Hold,
    };

    internal static XrUiConfirm Strongest(XrUiConfirm a, XrUiConfirm? b) => b is XrUiConfirm x && (int)x > (int)a ? x : a;
}
