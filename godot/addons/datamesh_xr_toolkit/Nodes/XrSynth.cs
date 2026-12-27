// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>An interaction cue synthesised by <see cref="XrSynth"/>; the add-on ships no audio files.</summary>
public enum XrCue
{
    /// <summary>A pointer or fingertip started hovering a control: a soft, high blip.</summary>
    Hover,

    /// <summary>A control latched down: a short, low click.</summary>
    Press,

    /// <summary>A pressed control came back up: a short click, higher than <see cref="Press"/>.</summary>
    Release,

    /// <summary>A hold-to-confirm completed: two rising tones.</summary>
    Confirm,
}

/// <summary>
/// Synthesised sound: the interaction cues (the same tone recipes as the Android toolkit's sounds), seamless loop noise,
/// and conversion to an <see cref="AudioStreamWav"/> that loops safely on Android.
/// </summary>
public static class XrSynth
{
    /// <summary>The sample rate of the cues, Hz.</summary>
    public const int DefaultSampleRate = 48_000;

    /// <summary>
    /// Samples appended after a loop's end. Godot's WAV player reads the <c>LoopEnd</c> sample itself (inclusive) before
    /// it jumps back, so a loop that ends exactly at the data's end reads past it. On a desktop that happens to be
    /// harmless; on Android large buffers are followed by a guard page and the read crashes the app. The pad repeats
    /// the loop's first samples, so the extra reads also sound right.
    /// </summary>
    public const int LoopPad = 8;

    private readonly record struct Tone(double FromHz, double ToHz, double Ms, double Level, double DecayMs);

    private static readonly Dictionary<XrCue, AudioStreamWav> cache = new();

    private static Tone[] Recipe(XrCue cue) => cue switch
    {
        XrCue.Hover => new[] { new Tone(1320, 1400, 30, 0.22, 12) },
        XrCue.Press => new[] { new Tone(900, 600, 40, 0.55, 12) },
        XrCue.Release => new[] { new Tone(1100, 1250, 35, 0.4, 10) },
        XrCue.Confirm => new[] { new Tone(880, 880, 55, 0.4, 25), new Tone(1320, 1320, 70, 0.4, 30) },
        _ => throw new ArgumentOutOfRangeException(nameof(cue)),
    };

    /// <summary>The length of <paramref name="cue"/>, milliseconds.</summary>
    public static int DurationMs(XrCue cue)
    {
        double ms = 0;
        foreach (Tone t in Recipe(cue)) ms += t.Ms;
        return (int)ms;
    }

    /// <summary>
    /// <paramref name="cue"/> as mono samples in -1..1: sine glides with a 2 ms attack, an exponential decay and a 3 ms
    /// fade, so the cue neither clicks when it starts nor when it stops. Deterministic.
    /// </summary>
    public static double[] Cue(XrCue cue, int sampleRate = DefaultSampleRate)
    {
        Tone[] tones = Recipe(cue);
        int total = 0;
        foreach (Tone t in tones) total += (int)(t.Ms * sampleRate / 1000);
        var wave = new double[total];
        int i = 0;
        foreach (Tone tone in tones)
        {
            int n = (int)(tone.Ms * sampleRate / 1000);
            int attack = Math.Min(n / 4, sampleRate / 500), fade = Math.Min(n / 4, sampleRate / 333);
            double phase = 0;
            for (int k = 0; k < n; k++)
            {
                double f = tone.FromHz + (tone.ToHz - tone.FromHz) * k / n;
                phase += 2 * Math.PI * f / sampleRate;
                double env = tone.Level * Math.Exp(-(k * 1000.0 / sampleRate) / tone.DecayMs);
                if (k < attack) env *= (double)k / attack;
                if (k >= n - fade) env *= (double)(n - 1 - k) / fade;
                wave[i++] = Math.Sin(phase) * env;
            }
        }
        return wave;
    }

    /// <summary><paramref name="cue"/> as a stream, built once and cached.</summary>
    public static AudioStreamWav CueStream(XrCue cue)
    {
        if (!cache.TryGetValue(cue, out AudioStreamWav? stream)) cache[cue] = stream = Stream(DefaultSampleRate, false, Cue(cue));
        return stream;
    }

    /// <summary>Scales <paramref name="wave"/> in place to the root mean square <paramref name="rms"/> (silence stays silent).</summary>
    public static void Normalize(double[] wave, double rms)
    {
        double power = 0;
        foreach (double v in wave) power += v * v;
        if (power <= 0) return;
        double k = rms / Math.Sqrt(power / wave.Length);
        for (int i = 0; i < wave.Length; i++) wave[i] *= k;
    }

    /// <summary>
    /// Low-pass noise of <paramref name="length"/> samples whose end joins its start without a click, with an RMS of 1.
    /// The two-pole filter runs over the noise twice, so its state at the end continues into the start. A slow
    /// high-pass removes drift. Use it for wind, engine or room-tone loops (scale it down before converting).
    /// </summary>
    public static double[] LoopNoise(int length, int sampleRate, double cutoffHz, int seed)
    {
        var random = new Random(seed);
        var noise = new double[length];
        for (int i = 0; i < length; i++) noise[i] = random.NextDouble() * 2 - 1;
        double k = 1 - Math.Exp(-2 * Math.PI * cutoffHz / sampleRate), a = 0, b = 0, slow = 0;
        var result = new double[length];
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < length; i++)
            {
                a += (noise[i] - a) * k;
                b += (a - b) * k;
                slow += (b - slow) * 0.02;
                result[i] = b - slow;
            }
        Normalize(result, 1);
        return result;
    }

    /// <summary>
    /// Converts samples in -1..1 to a 16-bit <see cref="AudioStreamWav"/>, stereo when <paramref name="right"/> is
    /// given (same length as <paramref name="left"/>). A looping stream loops the whole wave and carries
    /// <see cref="LoopPad"/> extra samples after <c>LoopEnd</c>.
    /// </summary>
    public static AudioStreamWav Stream(int sampleRate, bool loop, double[] left, double[]? right = null)
    {
        if (right != null && right.Length != left.Length) throw new ArgumentException("Channels differ in length", nameof(right));
        int channels = right == null ? 1 : 2, count = left.Length + (loop ? LoopPad : 0);
        var data = new byte[count * 2 * channels];
        for (int i = 0; i < count; i++)
            for (int c = 0; c < channels; c++)
            {
                double v = (c == 0 ? left : right!)[i % left.Length];
                short s = (short)Math.Round(Math.Clamp(v, -1, 1) * short.MaxValue);
                int at = (i * channels + c) * 2;
                data[at] = (byte)s;
                data[at + 1] = (byte)(s >> 8);
            }
        var stream = new AudioStreamWav
        {
            Format = AudioStreamWav.FormatEnum.Format16Bits, MixRate = sampleRate, Stereo = channels == 2, Data = data,
        };
        if (loop)
        {
            stream.LoopMode = AudioStreamWav.LoopModeEnum.Forward;
            stream.LoopBegin = 0;
            stream.LoopEnd = left.Length;
        }
        return stream;
    }
}
