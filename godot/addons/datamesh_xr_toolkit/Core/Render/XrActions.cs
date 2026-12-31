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

    /// <summary>The ID descriptions name it by.</summary>
    public string Id { get; }

    /// <summary>How it must be confirmed.</summary>
    public XrUiConfirm Consequence { get; }

    /// <summary>What it does.</summary>
    public Action<XrActionCall> OnInvoke { get; }

    /// <inheritdoc/>
    public override string ToString() => $"XrAction({Id}, {Consequence})";
}

/// <summary>One invocation of an <see cref="XrAction"/>.</summary>
/// <param name="ActionId">The action's ID.</param>
/// <param name="ViewId">The ID of the view it was invoked from, or null.</param>
/// <param name="On">The new state, for an action invoked by a switch; null otherwise.</param>
/// <param name="ConfirmedBy"><see cref="XrUiConfirm.None"/> for a press or a phrase, <see cref="XrUiConfirm.Hold"/> for hold to confirm or a two-step confirmation.</param>
/// <param name="Fields">The view's input fields by name. Empty for now: input fields are kit nodes and fall back to hints.</param>
/// <param name="ConfirmedWith">The input that gave the confirmation, or null for an action run without one.</param>
public sealed record XrActionCall(string ActionId, string? ViewId, bool? On, XrUiConfirm ConfirmedBy,
    IReadOnlyDictionary<string, string> Fields, XrConfirmInput? ConfirmedWith);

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
