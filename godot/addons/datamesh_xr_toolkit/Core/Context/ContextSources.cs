// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;

// Context inputs for generated views (docs/context-inputs.md): what the wearer looks at, which part a recogniser
// guesses, which task step is running. The C# port of the Kotlin toolkit-core package com.datamesh.xr.toolkit.context.
// The toolkit only defines these and ships settable sources; it recognises nothing.
namespace DataMesh.Xr.Context;

/// <summary>
/// Which entity the wearer looks at now. The app or a connector implements it (from a head-gaze or pointer hit test,
/// or eye tracking where the device has it); the toolkit only defines the interface and ships
/// <see cref="FixedGazeTargetSource"/>. Entities are opaque IDs: the toolkit never interprets them.
/// </summary>
/// <remarks>
/// The Kotlin interface has a <c>StateFlow</c>; here <see cref="Target"/> is the current value and
/// <see cref="TargetChanged"/> fires when it changes. That is the only difference in behaviour.
/// </remarks>
public interface IGazeTargetSource
{
    /// <summary>What kind of source this is, for logs and audit only (for example "head", "eye", "pointer").</summary>
    string Kind { get; }

    /// <summary>The entity the gaze is on, or null when it is on none (or the source does not know).</summary>
    string? Target { get; }

    /// <summary>Raised with the new target whenever it changes (never for an unchanged one).</summary>
    event Action<string?>? TargetChanged;
}

/// <summary>
/// A recogniser's guess at which part the wearer is dealing with: an opaque ID and the recogniser's own score. A plain
/// class (fields can be added later); two guesses are equal when all their values are.
/// </summary>
public sealed class PartGuess : IEquatable<PartGuess>
{
    /// <summary>A guess; the part must not be empty and the confidence must be from 0 to 1.</summary>
    /// <param name="part">The part's opaque ID; the toolkit never interprets it.</param>
    /// <param name="confidence">The recogniser's own score, from 0 to 1: not calibrated, not a probability, not a measurement.</param>
    /// <param name="timeMs">When the source made the guess, on the caller's clock (milliseconds).</param>
    /// <exception cref="ArgumentException">An empty part, or a confidence outside 0 to 1 (or NaN).</exception>
    public PartGuess(string part, float confidence, long timeMs)
    {
        if (string.IsNullOrEmpty(part)) throw new ArgumentException("part must not be empty", nameof(part));
        if (!(confidence >= 0f && confidence <= 1f))
            throw new ArgumentException($"confidence must be from 0 to 1, got {confidence}", nameof(confidence));
        Part = part;
        Confidence = confidence;
        TimeMs = timeMs;
    }

    /// <summary>The part's opaque ID; the toolkit never interprets it.</summary>
    public string Part { get; }

    /// <summary>
    /// The recogniser's own score, from 0 to 1. It is not calibrated, not a probability and not a measurement: compare
    /// it only with other scores from the same source.
    /// </summary>
    public float Confidence { get; }

    /// <summary>When the source made this guess, on the caller's clock (milliseconds).</summary>
    public long TimeMs { get; }

    /// <inheritdoc />
    public bool Equals(PartGuess? other) =>
        other is not null && Part == other.Part && Confidence == other.Confidence && TimeMs == other.TimeMs;

    /// <inheritdoc />
    public override bool Equals(object? obj) => obj is PartGuess g && Equals(g);

    /// <inheritdoc />
    public override int GetHashCode() => HashCode.Combine(Part, Confidence, TimeMs);

    /// <summary>Value equality.</summary>
    public static bool operator ==(PartGuess? a, PartGuess? b) => a is null ? b is null : a.Equals(b);

    /// <summary>Value inequality.</summary>
    public static bool operator !=(PartGuess? a, PartGuess? b) => !(a == b);

    /// <inheritdoc />
    public override string ToString() => $"PartGuess(part={Part}, confidence={Confidence}, timeMs={TimeMs})";
}

/// <summary>
/// Which part the wearer is dealing with, as a connector's recogniser guesses it. The toolkit ships no recognition: it
/// only defines the interface, ships <see cref="FixedRecognisedPartSource"/>, and passes the guess on as it is.
/// </summary>
public interface IRecognisedPartSource
{
    /// <summary>What kind of source this is, for logs and audit only (for example "visual", "barcode", "manual").</summary>
    string Kind { get; }

    /// <summary>The latest guess, or null when there is none now.</summary>
    PartGuess? Part { get; }

    /// <summary>Raised with the new guess whenever it changes (never for an equal one).</summary>
    event Action<PartGuess?>? PartChanged;
}

/// <summary>
/// Which step of a task the wearer is on, as the app or a connector (a work order, a checklist) knows it. The toolkit
/// only defines the interface and ships <see cref="FixedTaskStepSource"/>; it never interprets the step.
/// </summary>
public interface ITaskStepSource
{
    /// <summary>What kind of source this is, for logs and audit only (for example "checklist", "work-order").</summary>
    string Kind { get; }

    /// <summary>The current step's opaque ID, or null when no task is running.</summary>
    string? Step { get; }

    /// <summary>Raised with the new step whenever it changes (never for an unchanged one).</summary>
    event Action<string?>? StepChanged;
}

/// <summary>
/// An <see cref="IGazeTargetSource"/> whose target the caller sets: for samples, tests, a simulator, or a game that
/// knows what is looked at. Thread-safe: <see cref="Set"/> may be called from any thread; the event is raised on the
/// calling thread, outside the lock.
/// </summary>
public sealed class FixedGazeTargetSource : IGazeTargetSource
{
    private readonly object gate = new();
    private string? target;

    /// <summary>A source starting at <paramref name="target"/>, named <paramref name="kind"/> for logs.</summary>
    public FixedGazeTargetSource(string? target = null, string kind = "fixed")
    {
        this.target = target;
        Kind = kind;
    }

    /// <inheritdoc />
    public string Kind { get; }

    /// <inheritdoc />
    public string? Target { get { lock (gate) return target; } }

    /// <inheritdoc />
    public event Action<string?>? TargetChanged;

    /// <summary>Sets the target (null for none); <see cref="TargetChanged"/> fires unless it is unchanged.</summary>
    public void Set(string? target)
    {
        string? old;
        lock (gate)
        {
            old = this.target;
            this.target = target;
        }
        if (old != target) TargetChanged?.Invoke(target);
    }
}

/// <summary>
/// An <see cref="IRecognisedPartSource"/> whose guess the caller sets: for samples, tests and a simulator. It
/// recognises nothing. Thread-safe: <see cref="Set"/> may be called from any thread; the event is raised on the calling
/// thread, outside the lock.
/// </summary>
public sealed class FixedRecognisedPartSource : IRecognisedPartSource
{
    private readonly object gate = new();
    private PartGuess? part;

    /// <summary>A source starting at <paramref name="part"/>, named <paramref name="kind"/> for logs.</summary>
    public FixedRecognisedPartSource(PartGuess? part = null, string kind = "fixed")
    {
        this.part = part;
        Kind = kind;
    }

    /// <inheritdoc />
    public string Kind { get; }

    /// <inheritdoc />
    public PartGuess? Part { get { lock (gate) return part; } }

    /// <inheritdoc />
    public event Action<PartGuess?>? PartChanged;

    /// <summary>Sets the guess (null for none); <see cref="PartChanged"/> fires unless it equals the current one.</summary>
    public void Set(PartGuess? part)
    {
        PartGuess? old;
        lock (gate)
        {
            old = this.part;
            this.part = part;
        }
        if (old != part) PartChanged?.Invoke(part);
    }
}

/// <summary>
/// An <see cref="ITaskStepSource"/> whose step the caller sets: for samples, tests, or a game that runs its own steps.
/// Thread-safe: <see cref="Set"/> may be called from any thread; the event is raised on the calling thread, outside the
/// lock.
/// </summary>
public sealed class FixedTaskStepSource : ITaskStepSource
{
    private readonly object gate = new();
    private string? step;

    /// <summary>A source starting at <paramref name="step"/>, named <paramref name="kind"/> for logs.</summary>
    public FixedTaskStepSource(string? step = null, string kind = "fixed")
    {
        this.step = step;
        Kind = kind;
    }

    /// <inheritdoc />
    public string Kind { get; }

    /// <inheritdoc />
    public string? Step { get { lock (gate) return step; } }

    /// <inheritdoc />
    public event Action<string?>? StepChanged;

    /// <summary>Sets the step (null when no task is running); <see cref="StepChanged"/> fires unless it is unchanged.</summary>
    public void Set(string? step)
    {
        string? old;
        lock (gate)
        {
            old = this.step;
            this.step = step;
        }
        if (old != step) StepChanged?.Invoke(step);
    }
}
