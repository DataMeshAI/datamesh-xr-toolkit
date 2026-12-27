// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Interaction;

// Which way the user is interacting right now, so hints and presenters can follow it. The same rule as the Kotlin
// toolkit: the latest input that keeps coming wins, after a hold time. Apps (or the add-on's nodes) report each
// effective input; nothing here reads a device.
namespace DataMesh.Xr.Input;

/// <summary>A way of interacting with the app (the Kotlin toolkit's <c>InputModality</c>).</summary>
public enum InputModality
{
    /// <summary>A fingertip pushing on a control.</summary>
    HandPoke,

    /// <summary>A hand ray, selecting with a pinch.</summary>
    HandRaycast,

    /// <summary>Gaze (the head, until eye tracking is available) aims, a pinch selects.</summary>
    GazePinch,

    /// <summary>A motion controller's ray and buttons, or a gamepad.</summary>
    Controller,

    /// <summary>A mouse, for example on a desk or in the editor.</summary>
    Mouse,

    /// <summary>A touch on a flat touch screen.</summary>
    SurfaceTouch,

    /// <summary>Keyboard, D-pad or touchpad focus.</summary>
    Focus,

    /// <summary>Spoken commands.</summary>
    Voice,

    /// <summary>The head's gaze resting on a control until a dwell time completes.</summary>
    GazeDwell,
}

/// <summary>Settings for <see cref="InputModalityTracker"/>. The defaults are starting points; tune them on a device.</summary>
public sealed record ModalityConfig
{
    /// <summary>Every modality.</summary>
    public static readonly IReadOnlySet<InputModality> All = new HashSet<InputModality>((InputModality[])Enum.GetValues(typeof(InputModality)));

    private readonly long holdMs = 800L;

    /// <summary>The settings, with <paramref name="Enabled"/> null for every modality.</summary>
    /// <param name="Enabled">The modalities the tracker may switch to, or null for <see cref="All"/>.</param>
    /// <param name="UseHeadForGaze">See <see cref="UseHeadForGaze"/>.</param>
    /// <param name="HoldMs">See <see cref="HoldMs"/>.</param>
    /// <exception cref="ArgumentOutOfRangeException"><paramref name="HoldMs"/> is negative.</exception>
    public ModalityConfig(IReadOnlySet<InputModality>? Enabled = null, bool UseHeadForGaze = true, long HoldMs = 800L)
    {
        this.Enabled = Enabled ?? All;
        this.UseHeadForGaze = UseHeadForGaze;
        this.HoldMs = HoldMs;
    }

    /// <summary>The modalities the tracker may switch to; reports of the others are ignored. Default: <see cref="All"/>.</summary>
    public IReadOnlySet<InputModality> Enabled { get; init; }

    /// <summary>
    /// Whether the gaze modalities (<see cref="InputModality.GazePinch"/>, <see cref="InputModality.GazeDwell"/>) aim
    /// with the head (true, the only option until eye tracking is available to apps) rather than the eyes. The tracker
    /// does not use it; it is there for the code that turns gaze into input and reads the same settings.
    /// </summary>
    public bool UseHeadForGaze { get; init; }

    /// <summary>
    /// How long a new modality must keep being reported before it becomes active, milliseconds (default 800). 0
    /// switches on the first report. Must not be negative.
    /// </summary>
    /// <exception cref="ArgumentOutOfRangeException">The value is negative.</exception>
    public long HoldMs
    {
        get => holdMs;
        init => holdMs = value >= 0L ? value : throw new ArgumentOutOfRangeException(nameof(HoldMs), value, "holdMs must not be negative");
    }
}

/// <summary>
/// Follows the modality the user is interacting with: <see cref="Active"/>, from the inputs you
/// <see cref="Report"/>.
/// </summary>
/// <remarks>
/// <para>
/// The rule: the first reported modality becomes active at once. Another modality becomes active when it is reported
/// again at least <see cref="ModalityConfig.HoldMs"/> after its first report, with no report of the active modality in
/// between (a report of the active one cancels the change). So a stray event does not flip the UI, and two inputs used
/// at once keep the one already active. A modality reported only once (a single voice command) does not take over; use
/// <see cref="Override"/> to switch at once. Reports of modalities not in <see cref="ModalityConfig.Enabled"/> are
/// ignored.
/// </para>
/// <para>
/// The Kotlin tracker exposes <c>active</c> as a <c>StateFlow</c>; here it is the <see cref="Active"/> property and the
/// <see cref="ActiveChanged"/> event, which fires only when the value really changes. That is the only difference in
/// shape. Call it from one thread. A report of the active modality (the usual case, every frame) neither reads the
/// clock nor allocates.
/// </para>
/// </remarks>
public sealed class InputModalityTracker
{
    private readonly ModalityConfig config;
    private readonly Func<long> clock;
    private InputModality? automatic;
    private InputModality? overridden;
    private InputModality? candidate;
    private long candidateSinceMs;

    /// <summary>A tracker with <paramref name="config"/> (null: the defaults) on <paramref name="clock"/>.</summary>
    /// <param name="config">The settings; null for <see cref="ModalityConfig"/>'s defaults.</param>
    /// <param name="clock">The current time in milliseconds (in Godot, <c>Time.GetTicksMsec</c>); tests pass a virtual clock.</param>
    public InputModalityTracker(ModalityConfig? config, Func<long> clock)
    {
        this.config = config ?? new ModalityConfig();
        this.clock = clock ?? throw new ArgumentNullException(nameof(clock));
    }

    /// <summary>The settings.</summary>
    public ModalityConfig Config => config;

    /// <summary>The modality in use: null until the first report, or as set by <see cref="Override"/>.</summary>
    public InputModality? Active { get; private set; }

    /// <summary>Raised with the new <see cref="Active"/> whenever it changes (never for an unchanged value).</summary>
    public event Action<InputModality?>? ActiveChanged;

    /// <summary>
    /// Reports one effective input in <paramref name="modality"/>: a hover, press, key, pointer event or recognised
    /// command. Call it for every such input (every frame for a hand that is hovering or pressing). While
    /// <see cref="Override"/> is in force the report still updates the automatic choice, which takes over again when
    /// the override ends.
    /// </summary>
    public void Report(InputModality modality)
    {
        if (!config.Enabled.Contains(modality)) return;
        InputModality? current = automatic;
        if (current == null) SwitchTo(modality);
        else if (modality == current) candidate = null;
        else if (candidate != modality)
        {
            if (config.HoldMs == 0L) SwitchTo(modality);
            else
            {
                candidate = modality;
                candidateSinceMs = clock();
            }
        }
        else if (clock() - candidateSinceMs >= config.HoldMs) SwitchTo(modality);
    }

    /// <summary>
    /// Sets <see cref="Active"/> to <paramref name="modality"/> until called again, whatever is reported, for example
    /// from a settings switch; null goes back to the automatic choice.
    /// </summary>
    public void Override(InputModality? modality)
    {
        overridden = modality;
        Publish(modality ?? automatic);
    }

    private void SwitchTo(InputModality modality)
    {
        automatic = modality;
        candidate = null;
        if (overridden == null) Publish(modality);
    }

    private void Publish(InputModality? value)
    {
        if (value == Active) return;
        Active = value;
        ActiveChanged?.Invoke(value);
    }
}

/// <summary>Conversions to <see cref="InputModality"/>.</summary>
public static class InputModalityExtensions
{
    /// <summary>
    /// The modality of a toolkit interactor: <see cref="InteractorKind.Poke"/> is <see cref="InputModality.HandPoke"/>,
    /// <see cref="InteractorKind.FarRay"/> <see cref="InputModality.HandRaycast"/> (the toolkit's far rays come from
    /// hands), <see cref="InteractorKind.GazeDwell"/>, <see cref="InteractorKind.Voice"/> and
    /// <see cref="InteractorKind.Focus"/> the modality of the same name. <see cref="InteractorKind.Touch"/> is null: it
    /// may be a finger on a screen or the system's pointer, so it says nothing certain.
    /// </summary>
    public static InputModality? ToInputModality(this Interactor interactor) => interactor.Kind switch
    {
        InteractorKind.Poke => InputModality.HandPoke,
        InteractorKind.FarRay => InputModality.HandRaycast,
        InteractorKind.GazeDwell => InputModality.GazeDwell,
        InteractorKind.Voice => InputModality.Voice,
        InteractorKind.Focus => InputModality.Focus,
        _ => null,
    };
}
