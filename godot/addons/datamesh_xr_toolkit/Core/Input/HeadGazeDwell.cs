// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

// Head-gaze dwell: look at a button and hold the look to select it, hands free. The ray is the head's forward (no eye
// tracking). It works on the same FarTarget list as FarPointer and produces the same PokeResult per target, so buttons
// draw it without change. The C# port of Kotlin's toolkit-core HeadGazeDwell.kt.
namespace DataMesh.Xr.Input;

/// <summary>Tuning for <see cref="DwellTimer{TKey}"/> and <see cref="HeadGazeDwell"/>. Starting points to tune on a device.</summary>
/// <param name="DwellMs">How long the look must stay on a button to select it, milliseconds.</param>
/// <param name="CooldownMs">After a selection, no new dwell starts for this long, milliseconds.</param>
/// <param name="GraceMs">Looking off a button for less than this (head jitter, a blink of tracking) keeps its progress;
/// the progress does not advance meanwhile, milliseconds.</param>
/// <param name="HitRadiusM">Once the look is on a button, it stays on it while the ray is within this distance outside
/// the button's edge (so small head tremor does not drop it), metres.</param>
/// <param name="MaxDistanceM">Targets farther along the ray than this are ignored, metres.</param>
public sealed record DwellConfig(
    long DwellMs = 1_000L,
    long CooldownMs = 500L,
    long GraceMs = 150L,
    float HitRadiusM = 0.01f,
    float MaxDistanceM = 10f);

/// <summary>The timer after one <see cref="DwellTimer{TKey}.Update"/>.</summary>
/// <param name="Key">What the look is on (kept through the grace time), or null.</param>
/// <param name="Progress">0..1 toward selecting <paramref name="Key"/>.</param>
/// <param name="Fired">True on the one update that selects <paramref name="Key"/>.</param>
public readonly record struct DwellState<TKey>(TKey? Key, float Progress = 0f, bool Fired = false) where TKey : struct, IEquatable<TKey>;

/// <summary>
/// The dwell timer on its own, over any value keys (a button index, an entity index, a list row): feed it what the look
/// is on each frame and it says how far the dwell is and when it fires. Pure, on the caller's clock, and it allocates
/// nothing (the Kotlin timer takes any object; here a key is a value type, so nothing is boxed).
/// <list type="bullet">
/// <item>Progress runs from 0 to 1 over <see cref="DwellConfig.DwellMs"/> while the same key is fed.</item>
/// <item>A different key starts over at once. No key (null) for up to <see cref="DwellConfig.GraceMs"/> holds the
/// progress; longer drops it.</item>
/// <item>At 1 it fires once. It does not fire again on the same key until the look leaves it (beyond the grace) and
/// comes back, and no key starts a new dwell within <see cref="DwellConfig.CooldownMs"/> of a fire.</item>
/// </list>
/// </summary>
/// <typeparam name="TKey">The key type, compared by value.</typeparam>
public sealed class DwellTimer<TKey> where TKey : struct, IEquatable<TKey>
{
    private readonly DwellConfig config;
    private TKey? key;
    private long accumulatedMs;
    private long lastMs;
    private bool hasLastMs;
    private long? offSinceMs;
    private bool done;
    private long? lastFireMs;

    /// <summary>A timer with <paramref name="config"/> (default <see cref="DwellConfig"/>).</summary>
    public DwellTimer(DwellConfig? config = null) => this.config = config ?? new DwellConfig();

    /// <summary>Feeds what the look is on now (<paramref name="on"/>, or null for nothing) at <paramref name="timeMs"/>.</summary>
    public DwellState<TKey> Update(TKey? on, long timeMs)
    {
        long dt = hasLastMs ? Math.Max(timeMs - lastMs, 0L) : 0L;
        lastMs = timeMs;
        hasLastMs = true;
        if (on is not TKey k)
        {
            offSinceMs ??= timeMs;
            if (key != null && timeMs - offSinceMs.Value < config.GraceMs) return new DwellState<TKey>(key, Progress());
            Clear();
            return default;
        }
        // Back from a look away within the grace: the time away does not count.
        bool returning = offSinceMs != null;
        offSinceMs = null;
        if (key is not TKey held || !held.Equals(k))
        {
            Clear();
            key = k;
            return new DwellState<TKey>(k, 0f);
        }
        if (done || Cooling(timeMs)) return new DwellState<TKey>(key, Progress());
        // Only the time after the cool-down ended counts.
        long counted = returning ? 0L : dt;
        accumulatedMs += lastFireMs is long fire ? Math.Min(counted, timeMs - (fire + config.CooldownMs)) : counted;
        if (accumulatedMs >= config.DwellMs)
        {
            done = true;
            lastFireMs = timeMs;
            return new DwellState<TKey>(key, 1f, true);
        }
        return new DwellState<TKey>(key, Progress());
    }

    /// <summary>Drops the dwell in progress (the cool-down still runs).</summary>
    public void Reset()
    {
        Clear();
        hasLastMs = false;
        offSinceMs = null;
    }

    private void Clear()
    {
        key = null;
        accumulatedMs = 0L;
        done = false;
    }

    private bool Cooling(long timeMs) => lastFireMs is long fire && timeMs - fire < config.CooldownMs;

    private float Progress() =>
        done ? 1f : config.DwellMs <= 0L ? 0f : Math.Clamp((float)accumulatedMs / config.DwellMs, 0f, 1f);
}

/// <summary>The result of one <see cref="HeadGazeDwell.Update(Ray3?, IReadOnlyList{FarTarget}, long)"/>.</summary>
/// <param name="Targets">What each target's buttons should draw and which was selected, by target index (the
/// <see cref="PokeResult"/> shape of poke and <see cref="FarPointer"/>): the button under the look is NEAR with
/// proximity 1 and depth = dwell progress.</param>
/// <param name="Ray">The head ray used, or null when there was no head pose.</param>
/// <param name="Hit">The nearest hit, or null.</param>
/// <param name="Dwelling">The button the look is on as (target index, button index), or null.</param>
/// <param name="Progress">0..1 toward selecting <paramref name="Dwelling"/> (draw it with a dwell ring).</param>
public sealed record DwellResult(
    IReadOnlyList<PokeResult> Targets,
    Ray3? Ray = null,
    FarHit? Hit = null,
    (int Target, int Button)? Dwelling = null,
    float Progress = 0f)
{
    /// <summary>The selection of this update as (target index, button index), or null.</summary>
    public (int Target, int Button)? Clicked
    {
        get
        {
            for (int i = 0; i < Targets.Count; i++)
            {
                if (Targets[i].Clicked is int b) return (i, b);
            }
            return null;
        }
    }
}

/// <summary>
/// Head-gaze dwell over any list of <see cref="FarTarget"/>s: the ray from the head (its forward) picks the button, a
/// <see cref="DwellTimer{TKey}"/> selects it after <see cref="DwellConfig.DwellMs"/>. The hit test is
/// <see cref="FarPointer.HitTest"/> (nearest front face wins; a target's bounds block what is behind them). A disabled
/// button stops the ray but never dwells. A changed button list, like a lost head pose beyond the grace time, drops the
/// dwell.
/// </summary>
public sealed class HeadGazeDwell
{
    private readonly DwellConfig config;
    private readonly DwellTimer<(int Target, int Button)> timer;
    private PokeButton[][] layout = Array.Empty<PokeButton[]>();
    private PokeResult[] idle = Array.Empty<PokeResult>();
    private (int Target, int Button)? current;

    /// <summary>A dwell with <paramref name="config"/> (default <see cref="DwellConfig"/>).</summary>
    public HeadGazeDwell(DwellConfig? config = null)
    {
        this.config = config ?? new DwellConfig();
        timer = new DwellTimer<(int, int)>(this.config);
    }

    /// <summary>The head-gaze ray: from the eye along the head's forward.</summary>
    public static Ray3 Ray(Pose3 head) => new(head.Position, head.Forward);

    /// <summary>Feeds the <paramref name="head"/> pose (tracking space, or null when unknown), the targets and the time.</summary>
    public DwellResult Update(Pose3? head, IReadOnlyList<FarTarget> targets, long timeMs) =>
        Update(head is Pose3 h ? Ray(h) : null, targets, timeMs);

    /// <summary>Feeds a gaze <paramref name="ray"/> (unit direction, or null), the <paramref name="targets"/> and the time.</summary>
    public DwellResult Update(Ray3? ray, IReadOnlyList<FarTarget> targets, long timeMs)
    {
        if (!SameLayout(targets)) { CopyLayout(targets); timer.Reset(); current = null; }
        FarHit? hit = ray is Ray3 r ? FarPointer.HitTest(r, targets, config.MaxDistanceM) : null;
        (int Target, int Button)? on = hit is FarHit h && h.Button is int b && targets[h.Target].Buttons[b].Enabled ? (h.Target, b) : null;
        // Sticky: the button already dwelt on keeps the look while the ray is within the hit radius of its edge.
        if (ray is Ray3 rr && current is { } held && on != held && (hit == null || hit.Value.Button == null) && Near(rr, targets, held)) on = held;
        DwellState<(int Target, int Button)> s = timer.Update(on, timeMs);
        current = s.Key;
        if (s.Key is not { } at) return new DwellResult(idle, ray, hit);
        var results = new PokeResult[idle.Length];
        for (int i = 0; i < idle.Length; i++)
        {
            if (i != at.Target) { results[i] = idle[i]; continue; }
            var visuals = new PressVisual[idle[i].Visuals.Count];
            visuals[at.Button] = new PressVisual(PressPhase.Near, 1f, s.Progress);
            results[i] = new PokeResult(visuals, s.Fired ? at.Button : null);
        }
        return new DwellResult(results, ray, hit, at, s.Progress);
    }

    /// <summary>Drops any dwell in progress.</summary>
    public void Reset()
    {
        timer.Reset();
        current = null;
    }

    private bool Near(Ray3 ray, IReadOnlyList<FarTarget> targets, (int Target, int Button) at)
    {
        if (at.Target >= targets.Count) return false;
        FarTarget t = targets[at.Target];
        if (at.Button >= t.Buttons.Count || !t.Buttons[at.Button].Enabled) return false;
        RectM b = t.Buttons[at.Button].Rect;
        Ray3 local = ray.ToLocal(t.Pose);
        if (local.Origin.Z <= 0f || local.Direction.Z >= 0f) return false;
        Vec3 p = local.At(-local.Origin.Z / local.Direction.Z);
        float r = config.HitRadiusM;
        return new RectM(b.Left - r, b.Bottom - r, b.Right + r, b.Top + r).Contains(p.X, p.Y);
    }

    private bool SameLayout(IReadOnlyList<FarTarget> targets)
    {
        if (targets.Count != layout.Length) return false;
        for (int i = 0; i < layout.Length; i++)
        {
            IReadOnlyList<PokeButton> b = targets[i].Buttons;
            PokeButton[] old = layout[i];
            if (b.Count != old.Length) return false;
            for (int k = 0; k < old.Length; k++)
            {
                if (b[k] != old[k]) return false;
            }
        }
        return true;
    }

    private void CopyLayout(IReadOnlyList<FarTarget> targets)
    {
        layout = new PokeButton[targets.Count][];
        idle = new PokeResult[targets.Count];
        for (int i = 0; i < layout.Length; i++)
        {
            IReadOnlyList<PokeButton> b = targets[i].Buttons;
            layout[i] = new PokeButton[b.Count];
            for (int k = 0; k < b.Count; k++) layout[i][k] = b[k];
            idle[i] = new PokeResult(new PressVisual[b.Count]);
        }
    }
}
