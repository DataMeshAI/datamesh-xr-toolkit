// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>Cue lengths and envelopes, seamless loop noise, and the loop pad that keeps Android from reading past the end.</summary>
public partial class SynthTest : XrTest
{
    /// <inheritdoc />
    protected override Task Run()
    {
        const int rate = 48_000;
        double[] wave = XrSynth.LoopNoise(rate / 2, rate, 800, seed: 7);
        using AudioStreamWav loop = XrSynth.Stream(rate, true, wave);
        Check("loop data carries the pad", loop.Data.Length == (wave.Length + XrSynth.LoopPad) * 2, loop.Data.Length);
        Check("loop ends at the wave's end", loop.LoopEnd == wave.Length && loop.LoopBegin == 0, loop.LoopEnd);
        Check("loop mode forward", loop.LoopMode == AudioStreamWav.LoopModeEnum.Forward);
        bool padRepeatsStart = true;
        for (int i = 0; i < XrSynth.LoopPad * 2; i++) padRepeatsStart &= loop.Data[wave.Length * 2 + i] == loop.Data[i];
        Check("pad repeats the first samples", padRepeatsStart);
        using AudioStreamWav stereo = XrSynth.Stream(rate, true, wave, wave);
        Check("stereo pad", stereo.Stereo && stereo.Data.Length == (wave.Length + XrSynth.LoopPad) * 4);
        using AudioStreamWav once = XrSynth.Stream(rate, false, wave);
        Check("one-shot has no pad", once.Data.Length == wave.Length * 2 && once.LoopMode == AudioStreamWav.LoopModeEnum.Disabled);

        double power = 0, step = 0;
        for (int i = 0; i < wave.Length; i++)
        {
            power += wave[i] * wave[i];
            if (i > 0) step = Math.Max(step, Math.Abs(wave[i] - wave[i - 1]));
        }
        Check("noise RMS 1", Math.Abs(Math.Sqrt(power / wave.Length) - 1) < 1e-6);
        double seam = Math.Abs(wave[0] - wave[^1]);
        Check("noise loops without a jump", seam <= step * 1.01, $"seam {seam}, largest step {step}");

        foreach (XrCue cue in Enum.GetValues<XrCue>())
        {
            double[] pcm = XrSynth.Cue(cue, rate);
            Check($"{cue} length", pcm.Length == XrSynth.DurationMs(cue) * rate / 1000, pcm.Length);
            Check($"{cue} starts and ends silent", pcm[0] == 0 && Math.Abs(pcm[^1]) < 1e-9);
            double peak = 0;
            foreach (double v in pcm) peak = Math.Max(peak, Math.Abs(v));
            Check($"{cue} audible and in range", peak > 0.05 && peak <= 1, peak);
            Check($"{cue} stream cached", XrSynth.CueStream(cue) == XrSynth.CueStream(cue));
        }
        Check("press is 40 ms", XrSynth.DurationMs(XrCue.Press) == 40);
        return Task.CompletedTask;
    }
}
