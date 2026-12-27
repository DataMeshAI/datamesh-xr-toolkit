// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Input;

// One state for every interactive control, whatever drives it. Each source contributes a state per control; merging
// the contributions gives what the control draws. PressVisual converts to and from it without loss.
namespace DataMesh.Xr.Interaction;

/// <summary>The kind of input that hovers or selects a control.</summary>
public enum InteractorKind
{
    /// <summary>A fingertip pushing on the control's face.</summary>
    Poke,

    /// <summary>A hand ray, selecting with a pinch.</summary>
    FarRay,

    /// <summary>The head's gaze resting on the control; selection when a dwell time completes.</summary>
    GazeDwell,

    /// <summary>A spoken command for the control.</summary>
    Voice,

    /// <summary>A touch or click on a flat screen, or the system's own pointer.</summary>
    Touch,

    /// <summary>Keyboard, D-pad or touchpad focus.</summary>
    Focus,
}

/// <summary>One input that interacts with controls, for example the right hand's fingertip.</summary>
/// <param name="Kind">What kind of input it is.</param>
/// <param name="Side">Which hand, for hand-based kinds; null when it does not apply or is unknown.</param>
public readonly record struct Interactor(InteractorKind Kind, HandSide? Side = null);

/// <summary>
/// What a control should draw and how it is being interacted with. Immutable; build it with the constructor,
/// <c>with</c> or <see cref="Merge(InteractionState)"/>. Equality compares the interactor sets by content.
/// </summary>
public sealed record InteractionState
{
    private static readonly IReadOnlySet<Interactor> None = new HashSet<Interactor>();

    /// <summary>The interactors hovering the control (a fingertip near its face, a ray or gaze on it).</summary>
    public IReadOnlySet<Interactor> HoveredBy { get; init; } = None;

    /// <summary>The interactors selecting it right now (a poke pushed in, a pinch held, a completed dwell, a spoken command).</summary>
    public IReadOnlySet<Interactor> SelectedBy { get; init; } = None;

    /// <summary>Whether the control is latched down: it clicks when released.</summary>
    public bool Pressed { get; init; }

    /// <summary>Whether the control is on (toggles, checkboxes). Declared by the control, not by input sources.</summary>
    public bool Toggled { get; init; }

    /// <summary>Whether the control is disabled. Declared by the control, not by input sources.</summary>
    public bool Disabled { get; init; }

    /// <summary>0..1, how far selection has progressed: poke depth, pinch, dwell or hold progress.</summary>
    public float Selectedness { get; init; }

    /// <summary>0..1, how close the nearest interactor is (1 = touching), for the near glow.</summary>
    public float Proximity { get; init; }

    /// <summary>Nothing hovers or selects the control; not toggled, not disabled.</summary>
    public static readonly InteractionState Idle = new();

    /// <summary>Whether any interactor hovers the control.</summary>
    public bool Hovered => HoveredBy.Count > 0;

    /// <summary>Whether any interactor selects the control.</summary>
    public bool Selected => SelectedBy.Count > 0;

    /// <summary>Whether a spoken command for the control is selecting it.</summary>
    public bool Heard => SelectedBy.Any(i => i.Kind == InteractorKind.Voice);

    /// <summary>Whether any interactor of <paramref name="kind"/> hovers the control.</summary>
    public bool IsHoveredBy(InteractorKind kind) => HoveredBy.Any(i => i.Kind == kind);

    /// <summary>Whether any interactor of <paramref name="kind"/> selects the control.</summary>
    public bool IsSelectedBy(InteractorKind kind) => SelectedBy.Any(i => i.Kind == kind);

    /// <summary>
    /// This state combined with <paramref name="other"/>: the union of the interactor sets, any of the flags, and the
    /// larger selectedness and proximity.
    /// </summary>
    public InteractionState Merge(InteractionState other) => new()
    {
        HoveredBy = Union(HoveredBy, other.HoveredBy),
        SelectedBy = Union(SelectedBy, other.SelectedBy),
        Pressed = Pressed || other.Pressed,
        Toggled = Toggled || other.Toggled,
        Disabled = Disabled || other.Disabled,
        Selectedness = MathF.Max(Selectedness, other.Selectedness),
        Proximity = MathF.Max(Proximity, other.Proximity),
    };

    /// <summary>All <paramref name="states"/> merged; <see cref="Idle"/> when there are none.</summary>
    public static InteractionState Merge(IEnumerable<InteractionState> states) => states.Aggregate(Idle, (a, b) => a.Merge(b));

    /// <summary>
    /// The <see cref="PressVisual"/> a button draws: PRESSED when pressed, NEAR when hovered, IDLE otherwise, with the
    /// proximity and the selectedness (as the depth) passed through. A disabled state gives <see cref="PressVisual.Idle"/>.
    /// </summary>
    public PressVisual ToPressVisual() => Disabled
        ? PressVisual.Idle
        : new PressVisual(Pressed ? PressPhase.Pressed : Hovered ? PressPhase.Near : PressPhase.Idle, Proximity, Selectedness);

    /// <summary>
    /// <paramref name="visual"/> as the contribution of <paramref name="interactor"/>: NEAR hovers, PRESSED hovers,
    /// selects and presses; the depth becomes the selectedness. <c>FromPressVisual(v, i).ToPressVisual()</c> gives
    /// <c>v</c> back.
    /// </summary>
    public static InteractionState FromPressVisual(PressVisual visual, Interactor interactor)
    {
        IReadOnlySet<Interactor> by = new HashSet<Interactor> { interactor };
        return new InteractionState
        {
            HoveredBy = visual.Phase == PressPhase.Idle ? None : by,
            SelectedBy = visual.Phase == PressPhase.Pressed ? by : None,
            Pressed = visual.Phase == PressPhase.Pressed,
            Selectedness = visual.Depth,
            Proximity = visual.Proximity,
        };
    }

    /// <summary>Value equality, comparing the interactor sets by content.</summary>
    public bool Equals(InteractionState? other) =>
        other is not null && HoveredBy.SetEquals(other.HoveredBy) && SelectedBy.SetEquals(other.SelectedBy) &&
        Pressed == other.Pressed && Toggled == other.Toggled && Disabled == other.Disabled &&
        Selectedness.Equals(other.Selectedness) && Proximity.Equals(other.Proximity);

    /// <summary>A hash consistent with <see cref="Equals(InteractionState)"/>.</summary>
    public override int GetHashCode()
    {
        int sets = 0;
        foreach (Interactor i in HoveredBy) sets ^= i.GetHashCode();
        foreach (Interactor i in SelectedBy) sets ^= i.GetHashCode() * 31;
        return HashCode.Combine(sets, Pressed, Toggled, Disabled, Selectedness, Proximity);
    }

    private static IReadOnlySet<Interactor> Union(IReadOnlySet<Interactor> a, IReadOnlySet<Interactor> b)
    {
        if (b.Count == 0) return a;
        if (a.Count == 0) return b;
        var u = new HashSet<Interactor>(a);
        u.UnionWith(b);
        return u;
    }
}

/// <summary>Conversions between <see cref="PressVisual"/> and <see cref="InteractionState"/>.</summary>
public static class PressVisualExtensions
{
    /// <summary>This visual as the contribution of <paramref name="interactor"/> (see <see cref="InteractionState.FromPressVisual"/>).</summary>
    public static InteractionState ToInteractionState(this PressVisual visual, Interactor interactor) =>
        InteractionState.FromPressVisual(visual, interactor);
}
