// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;

// Voice: matching recognised text to commands. Godot has no speech recognizer of its own, so the app (or an engine
// plugin) supplies the transcripts; this part only matches them.
namespace DataMesh.Xr.Voice;

/// <summary>One possible reading of an utterance.</summary>
/// <param name="Text">The recognised text.</param>
/// <param name="Confidence">0 to 1, or null when the engine does not report one.</param>
public readonly record struct SpeechAlternative(string Text, float? Confidence = null);

/// <summary>One recognition result.</summary>
public sealed record SpeechResult
{
    /// <summary>A result with <paramref name="alternatives"/> (most likely first; at least one) and whether it is final.</summary>
    public SpeechResult(IReadOnlyList<SpeechAlternative> alternatives, bool isFinal)
    {
        if (alternatives.Count == 0) throw new ArgumentException("a result needs at least one alternative", nameof(alternatives));
        Alternatives = alternatives;
        IsFinal = isFinal;
    }

    /// <summary>A final result with one alternative: for example typed text, or a transcript from an engine without alternatives.</summary>
    public SpeechResult(string text) : this(new[] { new SpeechAlternative(text) }, true) { }

    /// <summary>What the engine heard, most likely first. Never empty.</summary>
    public IReadOnlyList<SpeechAlternative> Alternatives { get; }

    /// <summary>False for a partial result while the user is still speaking.</summary>
    public bool IsFinal { get; }

    /// <summary>The most likely text.</summary>
    public string Text => Alternatives[0].Text;
}
