// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Kit.Game;

/// <summary>A game cue as notes: each note <paramref name="EachS"/> seconds after the one before.</summary>
/// <param name="EachS">The time from one note to the next, seconds.</param>
/// <param name="NotesHz">The notes, Hz, in order.</param>
public sealed record XrToneCue(double EachS, IReadOnlyList<double> NotesHz);

/// <summary>
/// Game cues made of several notes, synthesised at run time like <see cref="XrSynth"/>'s interaction cues (no sound
/// files). Each note is a sine with a softer octave above it, a 4 ms attack and its own exponential decay, so it rings
/// on under the next note; the cue ends with a short tail and a fade to silence, so it does not click.
/// <see cref="Start"/>, <see cref="Gate"/>, <see cref="Finish"/> and <see cref="Record"/> are starting points: make
/// your own <see cref="XrToneCue"/> to change them. The interaction cues stay in <see cref="XrCue"/>.
/// </summary>
public static class XrGameCues
{
    /// <summary>How long a cue rings on after its last note starts, past its <see cref="XrToneCue.EachS"/>, seconds.</summary>
    public const double TailS = 0.16;

    /// <summary>How fast a note fades, per second (its level falls by e every 1 / DecayPerS seconds).</summary>
    public const double DecayPerS = 16;

    /// <summary>The peak level, 0..1, before the notes overlap.</summary>
    public const double Level = 0.45;

    /// <summary>A rising fifth: a round or a run starts.</summary>
    public static readonly XrToneCue Start = new(0.09, new[] { 660.0, 990.0 });

    /// <summary>A short rising fourth: a gate or a checkpoint passed.</summary>
    public static readonly XrToneCue Gate = new(0.07, new[] { 990.0, 1320.0 });

    /// <summary>A rising arpeggio: a run finished.</summary>
    public static readonly XrToneCue Finish = new(0.13, new[] { 784.0, 988.0, 1175.0, 1568.0 });

    /// <summary>A longer arpeggio that turns and comes back: a new best.</summary>
    public static readonly XrToneCue Record = new(0.11, new[] { 784.0, 988.0, 1175.0, 1568.0, 1976.0, 1568.0, 1976.0 });

    private static readonly Dictionary<XrToneCue, AudioStreamWav> cache = new();

    /// <summary>The cue as mono samples in -1..1, deterministic; the last sample is 0.</summary>
    public static double[] Samples(XrToneCue cue, int sampleRate = XrSynth.DefaultSampleRate)
    {
        if (cue.EachS <= 0) throw new ArgumentOutOfRangeException(nameof(cue), "EachS must be above 0");
        int step = (int)Math.Round(cue.EachS * sampleRate);
        int count = cue.NotesHz.Count;
        int total = Math.Max(1, step * count + (int)Math.Round(TailS * sampleRate));
        var wave = new double[total];
        int attack = Math.Max(1, sampleRate / 250), fade = Math.Min(total, Math.Max(1, sampleRate / 100));
        for (int n = 0; n < count; n++)
        {
            double w = 2 * Math.PI * cue.NotesHz[n] / sampleRate;
            for (int i = n * step, k = 0; i < total; i++, k++)
            {
                double env = Level * Math.Exp(-DecayPerS * k / sampleRate) * Math.Min(1.0, (double)k / attack);
                wave[i] += env * (Math.Sin(w * k) + 0.3 * Math.Sin(2 * w * k)) / 1.3;
            }
        }
        // The fade to silence over the last 10 ms, then a hard limit.
        for (int i = 0; i < total; i++)
        {
            double left = total - 1 - i;
            if (left < fade) wave[i] *= left / fade;
            wave[i] = Math.Clamp(wave[i], -1, 1);
        }
        return wave;
    }

    /// <summary>The cue as a stream, built once per cue and cached.</summary>
    public static AudioStreamWav Stream(XrToneCue cue)
    {
        if (!cache.TryGetValue(cue, out AudioStreamWav? s)) cache[cue] = s = XrSynth.Stream(XrSynth.DefaultSampleRate, false, Samples(cue));
        return s;
    }

    /// <summary>A cue of <paramref name="notesHz"/>, each <paramref name="eachS"/> seconds after the one before, as a new stream (not cached).</summary>
    public static AudioStreamWav Tones(double eachS, params double[] notesHz) =>
        XrSynth.Stream(XrSynth.DefaultSampleRate, false, Samples(new XrToneCue(eachS, notesHz)));
}
