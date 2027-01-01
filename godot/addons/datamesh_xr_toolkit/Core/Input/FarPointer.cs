// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

// Far pointing: a hand ray plus pinch selecting buttons on flat targets whose hit test the toolkit owns (the hand menu,
// app panels). It produces the same PokeResult as poke, so button visuals need no change.
namespace DataMesh.Xr.Input;

/// <summary>
/// One flat target for <see cref="FarPointer"/>: buttons on a panel, in the panel's local frame (as for
/// <see cref="PokeStateMachine"/>: origin at the centre, x right, y up, +z out of the face toward the user).
/// </summary>
/// <param name="Pose">The panel's centre in tracking space, +Z out of the face.</param>
/// <param name="Buttons">The buttons on its face.</param>
/// <param name="Bounds">The panel's whole face, or null. A ray that hits the face outside every button stops there (it
/// does not reach targets behind) only when bounds are given.</param>
public sealed record FarTarget(Pose3 Pose, IReadOnlyList<PokeButton> Buttons, RectM? Bounds = null);

/// <summary>
/// Tuning for <see cref="FarPointer"/>. Tune on your device. The nested configs are init properties:
/// <c>new FarPointerConfig { Pinch = new PinchConfig(0.025f) }</c>.
/// </summary>
/// <param name="MaxDistanceM">Targets farther along the ray than this are ignored, metres.</param>
/// <param name="DebounceMs">After a click, no new press starts for this long.</param>
public sealed record FarPointerConfig(float MaxDistanceM = 10f, long DebounceMs = 250L)
{
    /// <summary>The hand ray, for <see cref="FarPointer.Update(HandFrame?, Pose3?, IReadOnlyList{FarTarget}, long)"/> with a hand.</summary>
    public HandRayConfig Ray { get; init; } = new();

    /// <summary>The pinch thresholds, for <see cref="FarPointer.Update(HandFrame?, Pose3?, IReadOnlyList{FarTarget}, long)"/> with a hand.</summary>
    public PinchConfig Pinch { get; init; } = new();
}

/// <summary>Where a ray meets a target.</summary>
/// <param name="Target">The index of the target in the list passed to <see cref="FarPointer"/>.</param>
/// <param name="Button">The index of the button under the ray, or null when the ray hits the target's bounds between buttons.</param>
/// <param name="Point">The hit point in tracking space (for drawing the ray's end or a cursor).</param>
/// <param name="DistanceM">The distance from the ray's origin to <paramref name="Point"/>, metres.</param>
public readonly record struct FarHit(int Target, int? Button, Vec3 Point, float DistanceM)
{
    /// <summary>
    /// The opaque entity ID of the hit target, from <paramref name="entities"/> aligned with the targets passed to the
    /// hit test (entry <see cref="Target"/> is this hit's entity). Null when that entry is null or the list is shorter.
    /// Allocates nothing.
    /// </summary>
    public string? EntityIn(IReadOnlyList<string?> entities) => Target >= 0 && Target < entities.Count ? entities[Target] : null;
}

/// <summary>The result of one <see cref="FarPointer"/> update.</summary>
/// <param name="Targets">What each target's buttons should draw and which was clicked, by target index (the same
/// <see cref="PokeResult"/> a <see cref="PokeStateMachine"/> gives).</param>
/// <param name="Ray">The ray used, or null when there was none.</param>
/// <param name="Hit">The nearest hit, or null.</param>
/// <param name="Pinching">Whether the hand pinches.</param>
public sealed record FarPointerResult(IReadOnlyList<PokeResult> Targets, Ray3? Ray = null, FarHit? Hit = null, bool Pinching = false)
{
    /// <summary>The click of this update as (target index, button index), or null.</summary>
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
/// Far pointing for one hand over any list of <see cref="FarTarget"/>s (use one instance per hand). Each update takes
/// a ray and whether the hand pinches, or a hand frame (<see cref="HandRay"/> and <see cref="PinchRecognizer"/> inside).
/// <list type="bullet">
/// <item>The nearest front-facing hit within <see cref="FarPointerConfig.MaxDistanceM"/> wins across all targets; a
/// target's bounds block what is behind them. Hits from behind a face are ignored.</item>
/// <item>Hover: the enabled button under the ray is NEAR with proximity 1.</item>
/// <item>A pinch that STARTS on an enabled button presses it (PRESSED, depth 1), unless within
/// <see cref="FarPointerConfig.DebounceMs"/> of the previous click. A pinch already held when the ray arrives (or at
/// the first update, or across <see cref="Reset"/>) does nothing until it is released.</item>
/// <item>Releasing the pinch while the ray is still on the pressed button clicks it, once.</item>
/// <item>The ray leaving the pressed button, losing the ray or the hand, or a changed button list cancels the press:
/// no click. Moving targets (a pose change) do not cancel. With <see cref="PressSlopDeg"/> above 0, the ray still
/// counts as on the pressed button while it stays within that angle of the button's edges: closing and opening a
/// pinch moves the ray a little. Only the button the pinch started on is ever pressed or clicked; once cancelled, a
/// press stays cancelled until the pinch is released.</item>
/// </list>
/// A disabled button stays IDLE but still stops the ray.
/// </summary>
public sealed class FarPointer
{
    private readonly FarPointerConfig config;
    private readonly HandRay handRay;
    private readonly PinchRecognizer pinch;
    private PokeButton[][] layout = Array.Empty<PokeButton[]>();
    // Starts true so a pinch already held at the first update (or after a reset) must be released before it can press.
    private bool wasPinching = true;
    private (int Target, int Button)? pressed;
    private long? lastClickMs;
    private float pressSlopDeg, slopTan;

    /// <summary>
    /// How far the ray may leave the button a pinch pressed before the press cancels, as an angle seen from the eye,
    /// degrees (0 or more, below 45). 0 (the default) cancels as soon as the ray leaves the button's face. The margin
    /// around the button is this angle at the hit's distance from the head (the update with a hand) or from the ray's
    /// origin (the update with a ray, which has no head). A starting value to tune on a device, not a measure of
    /// pointing precision: about 1 degree covers the small slip of a ray as a pinch closes and opens. Within the
    /// margin the ray may cross the gap onto a neighbour's edge; the press stays with the button it started on, and
    /// the neighbour is neither lit nor clicked. The Godot node XrFarPointer sets 1 degree.
    /// </summary>
    public float PressSlopDeg
    {
        get => pressSlopDeg;
        set
        {
            if (!(value >= 0f && value < 45f)) throw new ArgumentOutOfRangeException(nameof(value), value, "PressSlopDeg must be in 0 until 45");
            pressSlopDeg = value;
            slopTan = MathF.Tan(value * MathF.PI / 180f);
        }
    }

    /// <summary>A pointer with <paramref name="config"/> (default <see cref="FarPointerConfig"/>).</summary>
    public FarPointer(FarPointerConfig? config = null)
    {
        this.config = config ?? new FarPointerConfig();
        handRay = new HandRay(this.config.Ray);
        pinch = new PinchRecognizer(this.config.Pinch);
    }

    /// <summary>
    /// Feeds <paramref name="hand"/> (the pointing hand) and the <paramref name="head"/> pose: the ray comes from
    /// <see cref="HandRay"/>, the pinch from <see cref="PinchRecognizer"/>.
    /// </summary>
    public FarPointerResult Update(HandFrame? hand, Pose3? head, IReadOnlyList<FarTarget> targets, long timeMs)
    {
        Ray3? ray = handRay.Update(hand, head, timeMs);
        bool pinching = pinch.Update(hand);
        return Update(ray, pinching, targets, timeMs, head?.Position);
    }

    /// <summary>
    /// Feeds a <paramref name="ray"/> (tracking space, unit direction, or null for none), whether the hand is
    /// <paramref name="pinching"/>, the <paramref name="targets"/> and the time.
    /// </summary>
    public FarPointerResult Update(Ray3? ray, bool pinching, IReadOnlyList<FarTarget> targets, long timeMs) =>
        Update(ray, pinching, targets, timeMs, null);

    /// <summary>The update with the <paramref name="eye"/> the press slop is measured from, or null for the ray's origin.</summary>
    private FarPointerResult Update(Ray3? ray, bool pinching, IReadOnlyList<FarTarget> targets, long timeMs, Vec3? eye)
    {
        if (!SameLayout(targets)) { CopyLayout(targets); pressed = null; }
        if (ray is not Ray3 r)
        {
            pressed = null; wasPinching = pinching;
            return new FarPointerResult(Idle(targets, null, null), Pinching: pinching);
        }

        FarHit? hit = HitTest(r, targets, config.MaxDistanceM);
        (int Target, int Button)? on = hit is FarHit h && h.Button is int b && targets[h.Target].Buttons[b].Enabled ? (h.Target, b) : null;
        bool started = pinching && !wasPinching;
        bool released = !pinching && wasPinching;
        wasPinching = pinching;
        (int Target, int Button)? clicked = null;
        if (pressed is { } p)
        {
            // Still on the pressed button: on its face, or (with a slop) within the margin around it, even where that
            // margin reaches a neighbour's edge.
            bool kept = on == p || WithinSlop(r, targets[p.Target], p.Button, eye);
            if (!kept) pressed = null;
            else if (released) { clicked = p; pressed = null; lastClickMs = timeMs; }
        }
        else if (started && on != null && !Debouncing(timeMs))
        {
            pressed = on;
        }

        // While a press holds, only its button is lit; otherwise the enabled button under the ray hovers.
        (int Target, int Button)? held = pressed;
        if ((held ?? on) is not { } lit) return new FarPointerResult(Idle(targets, null, clicked), r, hit, pinching);
        PressVisual visual = held != null ? new PressVisual(PressPhase.Pressed, 1f, 1f) : new PressVisual(PressPhase.Near, 1f, 0f);
        return new FarPointerResult(Idle(targets, (lit, visual), clicked), r, hit, pinching);
    }

    /// <summary>
    /// Whether <paramref name="ray"/> meets <paramref name="target"/>'s face within <see cref="PressSlopDeg"/> of
    /// button <paramref name="button"/>'s edges, seen from <paramref name="eye"/> (or the ray's origin).
    /// </summary>
    private bool WithinSlop(Ray3 ray, FarTarget target, int button, Vec3? eye)
    {
        if (slopTan <= 0f) return false;
        Ray3 local = ray.ToLocal(target.Pose);
        if (local.Origin.Z <= 0f || local.Direction.Z >= 0f) return false;
        float t = -local.Origin.Z / local.Direction.Z;
        if (t > config.MaxDistanceM) return false;
        float x = local.Origin.X + local.Direction.X * t;
        float y = local.Origin.Y + local.Direction.Y * t;
        float d = eye is Vec3 e ? e.DistanceTo(ray.At(t)) : t;
        float m = d * slopTan;
        RectM rect = target.Buttons[button].Rect;
        return x >= rect.Left - m && x <= rect.Right + m && y >= rect.Bottom - m && y <= rect.Top + m;
    }

    /// <summary>
    /// Drops any press in progress (no click) and the ray smoothing, for example when the targets hide. A pinch held
    /// across the reset must be released before it can press again.
    /// </summary>
    public void Reset() { pressed = null; wasPinching = true; handRay.Reset(); }

    private bool Debouncing(long timeMs) => lastClickMs is long last && timeMs - last < config.DebounceMs;

    /// <summary>One result per target, every button IDLE except <paramref name="lit"/>, with the click on its target.</summary>
    private static PokeResult[] Idle(IReadOnlyList<FarTarget> targets, ((int Target, int Button) At, PressVisual Visual)? lit, (int Target, int Button)? clicked)
    {
        var results = new PokeResult[targets.Count];
        for (int i = 0; i < results.Length; i++)
        {
            var visuals = new PressVisual[targets[i].Buttons.Count];
            if (lit is { } l && l.At.Target == i) visuals[l.At.Button] = l.Visual;
            results[i] = new PokeResult(visuals, clicked is { } c && c.Target == i ? c.Button : null);
        }
        return results;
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
        for (int i = 0; i < layout.Length; i++)
        {
            IReadOnlyList<PokeButton> b = targets[i].Buttons;
            layout[i] = new PokeButton[b.Count];
            for (int k = 0; k < b.Count; k++) layout[i][k] = b[k];
        }
    }

    /// <summary>
    /// The nearest front-facing hit of <paramref name="ray"/> (unit direction) on <paramref name="targets"/> within
    /// <paramref name="maxDistanceM"/>: a button, or a target's bounds between buttons. Null when nothing is hit.
    /// </summary>
    public static FarHit? HitTest(Ray3 ray, IReadOnlyList<FarTarget> targets, float maxDistanceM = float.MaxValue)
    {
        FarHit? best = null;
        for (int i = 0; i < targets.Count; i++)
        {
            FarTarget target = targets[i];
            Ray3 local = ray.ToLocal(target.Pose);
            // Front faces only: the ray starts in front of the face (+z) and travels into it.
            if (local.Origin.Z <= 0f || local.Direction.Z >= 0f) continue;
            float t = -local.Origin.Z / local.Direction.Z;
            if (t > maxDistanceM || (best is FarHit bh && t >= bh.DistanceM)) continue;
            Vec3 p = local.At(t);
            int? button = null;
            for (int k = 0; k < target.Buttons.Count; k++)
            {
                if (target.Buttons[k].Rect.Contains(p.X, p.Y)) { button = k; break; }
            }
            if (button != null || target.Bounds?.Contains(p.X, p.Y) == true) best = new FarHit(i, button, ray.At(t), t);
        }
        return best;
    }
}
