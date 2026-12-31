// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin HeadGazeDwellTest: the dwell timer and head-gaze dwell over far targets, on a virtual clock.</summary>
public class HeadGazeDwellTest
{
    private static readonly DwellConfig Config = new(DwellMs: 1_000, CooldownMs: 500, GraceMs: 150, HitRadiusM: 0.02f);

    // A panel 1 m ahead of a head at the origin, two 10 cm buttons side by side, centred at x = -0.06 and x = +0.06.
    private static readonly Pose3 Panel = new(new Vec3(0f, 0f, -1f), Quat.Identity);

    private static FarTarget[] Target(bool secondEnabled = true) => new[]
    {
        new FarTarget(Panel, new[]
        {
            new PokeButton(new RectM(-0.11f, -0.05f, -0.01f, 0.05f)),
            new PokeButton(new RectM(0.01f, -0.05f, 0.11f, 0.05f), secondEnabled),
        }),
    };

    /// <summary>A gaze from the origin at the panel point (x, y).</summary>
    private static Ray3 At(float x, float y = 0f) => Ray3.Of(Vec3.Zero, new Vec3(x, y, -1f));

    /// <summary>Runs the dwell from <paramref name="from"/> to <paramref name="to"/> ms in 16 ms steps looking along <paramref name="ray"/>.</summary>
    private static List<DwellResult> Run(HeadGazeDwell dwell, Ray3? ray, long from, long to, FarTarget[]? targets = null)
    {
        targets ??= Target();
        var output = new List<DwellResult>();
        for (long t = from; t <= to; t += 16) output.Add(dwell.Update(ray, targets, t));
        return output;
    }

    [Fact]
    public void TimerFiresOnceAfterTheDwellTime()
    {
        var timer = new DwellTimer<int>(Config);
        Assert.Equal(0f, timer.Update(1, 0).Progress);
        Assert.Equal(0.5f, timer.Update(1, 500).Progress, 4);
        Assert.False(timer.Update(1, 999).Fired);
        Assert.True(timer.Update(1, 1_000).Fired);
        DwellState<int> after = timer.Update(1, 3_000);
        Assert.False(after.Fired);
        Assert.Equal(1f, after.Progress);
    }

    [Fact]
    public void TimerStartsOverOnAnotherKey()
    {
        var timer = new DwellTimer<int>(Config);
        timer.Update(1, 0);
        timer.Update(1, 800);
        Assert.Equal(0f, timer.Update(2, 816).Progress);
        Assert.Equal(0.5f, timer.Update(2, 1_316).Progress, 4);
    }

    [Fact]
    public void TimerGraceHoldsTheProgressThenDropsIt()
    {
        var timer = new DwellTimer<int>(Config);
        timer.Update(1, 0);
        timer.Update(1, 600);
        DwellState<int> blink = timer.Update(null, 700);
        Assert.Equal(1, blink.Key);
        Assert.Equal(0.6f, blink.Progress, 4);
        // Back within the grace: the progress continues (without counting the time away).
        Assert.Equal(0.6f, timer.Update(1, 800).Progress, 4);
        Assert.Equal(0.8f, timer.Update(1, 1_000).Progress, 4);
        timer.Update(null, 1_016);
        DwellState<int> gone = timer.Update(null, 1_200);
        Assert.Null(gone.Key);
        Assert.Equal(0f, gone.Progress);
    }

    [Fact]
    public void TimerNeedsTheLookToLeaveAndTheCooldownToPass()
    {
        var timer = new DwellTimer<int>(Config);
        timer.Update(1, 0);
        Assert.True(timer.Update(1, 1_000).Fired);
        // Straight to another key: it waits for the cool-down before counting.
        timer.Update(2, 1_016);
        Assert.Equal(0f, timer.Update(2, 1_400).Progress);
        // After the cool-down it counts from there.
        timer.Update(2, 1_516);
        Assert.Equal(0.516f, timer.Update(2, 2_016).Progress, 3); // 16 ms after the cool-down, then 500 ms
        // Leaving 1 and coming back re-arms it.
        timer.Update(null, 2_100);
        timer.Update(null, 2_300);
        timer.Update(1, 2_316);
        Assert.True(timer.Update(1, 3_316).Fired);
    }

    [Fact]
    public void LookingAtAButtonFillsItsProgressAndSelectsOnce()
    {
        var dwell = new HeadGazeDwell(Config);
        List<DwellResult> results = Run(dwell, At(0.06f), 0, 1_600);
        DwellResult half = results.First(r => r.Progress >= 0.5f);
        Assert.Equal((0, 1), half.Dwelling);
        PressVisual v = half.Targets[0].Visuals[1];
        Assert.Equal(PressPhase.Near, v.Phase);
        Assert.Equal(half.Progress, v.Depth);
        Assert.Equal(PressVisual.Idle, half.Targets[0].Visuals[0]);
        Assert.Equal(1, results.Count(r => r.Clicked == (0, 1)));
    }

    [Fact]
    public void LookingAwayResetsTheProgress()
    {
        var dwell = new HeadGazeDwell(Config);
        Run(dwell, At(0.06f), 0, 600);
        Run(dwell, At(0.5f), 616, 1_000);
        DwellResult back = dwell.Update(At(0.06f), Target(), 1_016);
        Assert.Equal(0f, back.Progress);
        Assert.DoesNotContain(Run(dwell, At(0.06f), 1_032, 1_900), r => r.Clicked != null);
    }

    [Fact]
    public void HeadTremorAtTheEdgeKeepsTheDwell()
    {
        var dwell = new HeadGazeDwell(Config);
        Run(dwell, At(0.06f), 0, 400);
        // 1.5 cm past the button's right edge, inside the 2 cm hit radius: still on it, still filling.
        List<DwellResult> edge = Run(dwell, At(0.125f), 416, 1_200);
        Assert.All(edge, r => Assert.Equal((0, 1), r.Dwelling));
        Assert.Equal(1, edge.Count(r => r.Clicked == (0, 1)));
    }

    [Fact]
    public void TheHitRadiusDoesNotStartADwell()
    {
        var dwell = new HeadGazeDwell(Config);
        Assert.All(Run(dwell, At(0.125f), 0, 1_500), r => Assert.Null(r.Dwelling));
    }

    [Fact]
    public void DisabledButtonsStopTheRayButNeverDwell()
    {
        var dwell = new HeadGazeDwell(Config);
        List<DwellResult> r = Run(dwell, At(0.06f), 0, 1_500, Target(secondEnabled: false));
        Assert.All(r, x => Assert.True(x.Dwelling == null && x.Clicked == null));
        Assert.Equal(1, r[^1].Hit?.Button);
    }

    [Fact]
    public void NoHeadOrAChangedLayoutDropsTheDwell()
    {
        var dwell = new HeadGazeDwell(Config);
        Run(dwell, At(0.06f), 0, 600);
        Run(dwell, null, 616, 900);
        Assert.Equal(0f, dwell.Update(At(0.06f), Target(), 916).Progress);
        Run(dwell, At(0.06f), 932, 1_500);
        var changed = new[] { new FarTarget(Panel, Target()[0].Buttons.Append(new PokeButton(new RectM(0.2f, -0.05f, 0.3f, 0.05f))).ToArray()) };
        Assert.Equal(0f, dwell.Update(At(0.06f), changed, 1_516).Progress);
    }

    [Fact]
    public void HeadPoseGivesTheGazeRay()
    {
        var head = new Pose3(new Vec3(0f, 1.6f, 0f), Quat.AxisAngle(Vec3.Up, MathF.PI / 2));
        Ray3 ray = HeadGazeDwell.Ray(head);
        Assert.Equal(new Vec3(0f, 1.6f, 0f), ray.Origin);
        Assert.Equal(-1f, ray.Direction.X, 5);
        Assert.Equal(0f, ray.Direction.Z, 5);
    }
}
