// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// Tuning for <see cref="PinchDragStick"/>. Defaults are starting points; tune them on your device.
/// <c>new PinchDragStickConfig()</c> uses the default <see cref="PinchConfig"/>; the positional constructor takes it
/// first.
/// </summary>
/// <param name="Pinch">The pinch thresholds.</param>
/// <param name="Adaptive">An optional adaptive pinch release (off when null).</param>
/// <param name="TravelM">The drag, metres, that gives a full axis (1).</param>
/// <param name="DeadZoneM">The drag, metres, below which an axis stays 0.</param>
/// <param name="CrossConeY">Widens the Y dead zone by this fraction of the X drag (0 = no cross suppression).</param>
/// <param name="CrossConeX">Widens the X dead zone by this fraction of the Y drag (0 = no cross suppression).</param>
/// <param name="SmoothingHz">The drag smoothing cut-off for a still hand, hertz.</param>
/// <param name="SmoothingSpeedGain">Hertz added to the cut-off per metre per second the drag lags behind the hand.</param>
/// <param name="OpeningFreezeSpeed">Fingers opening faster than this, metres per second, freeze the drag (the pinch point jumps as a pinch ends).</param>
/// <param name="OpeningFreezeMs">The longest freeze, milliseconds; after it the drag follows again.</param>
/// <param name="LostGraceMs">A stick survives a tracking loss this long, milliseconds; after it, it is released.</param>
public sealed record PinchDragStickConfig(
    PinchConfig Pinch,
    AdaptivePinchRelease? Adaptive = null,
    float TravelM = 0.06f,
    float DeadZoneM = 0.008f,
    float CrossConeY = 0f,
    float CrossConeX = 0f,
    float SmoothingHz = 6f,
    float SmoothingSpeedGain = 30f,
    float OpeningFreezeSpeed = 0.08f,
    long OpeningFreezeMs = 120L,
    long LostGraceMs = 300L)
{
    /// <summary>All defaults, with the default <see cref="PinchConfig"/>.</summary>
    public PinchDragStickConfig() : this(new PinchConfig()) { }
}

/// <summary>The output of one <see cref="PinchDragStick.Update"/>.</summary>
/// <param name="Active">Whether a stick is held.</param>
/// <param name="Anchor">Where the pinch started (the stick's centre), or null when not active.</param>
/// <param name="Offset">The smoothed drag from the anchor, metres, in tracking space.</param>
/// <param name="Axes">The drag shaped to -1..1 per axis of the reference frame (dead zone, travel, cross cones).</param>
public readonly record struct StickState(bool Active, Vec3? Anchor, Vec3 Offset, Vec3 Axes)
{
    /// <summary>No stick.</summary>
    public static readonly StickState Inactive = new(false, null, Vec3.Zero, Vec3.Zero);
}

/// <summary>
/// A virtual joystick made by pinching: the pinch point at the start is the stick's centre and dragging the pinch
/// moves the stick; opening the fingers lets go. The drag is smoothed (more when the hand is slow), frozen for a
/// moment while the fingers open (so the release does not kick the stick), and shaped into axes relative to a
/// caller-supplied frame. A short tracking loss keeps the stick; a longer one releases it, and a new stick then needs a
/// new pinch. Use one instance per hand. Time is the caller's millisecond clock.
/// </summary>
public sealed class PinchDragStick
{
    private readonly PinchRecognizer pinch;
    private readonly PinchDragStickConfig config;
    private bool active;
    private bool mustOpen;
    private Vec3? anchor;
    private Vec3 drag;
    private float lastGap;
    private float opening;
    private long frozenMs;
    private long? lastT;

    /// <summary>A stick with <paramref name="config"/> (default <see cref="PinchDragStickConfig"/>).</summary>
    public PinchDragStick(PinchDragStickConfig? config = null)
    {
        this.config = config ?? new PinchDragStickConfig();
        pinch = new PinchRecognizer(this.config.Pinch, this.config.Adaptive);
    }

    /// <summary>The thresholds.</summary>
    public PinchDragStickConfig Config => config;

    /// <summary>Whether the hand is pinching, as last seen.</summary>
    public bool Pinching => pinch.Pinching;

    /// <summary>
    /// Feeds <paramref name="hand"/>'s latest frame at <paramref name="timeMs"/>. <paramref name="frame"/> is the axes'
    /// reference orientation (only its rotation is used; identity when null), for example the camera's level heading.
    /// </summary>
    public StickState Update(HandFrame? hand, long timeMs, Pose3? frame = null)
    {
        if (!HandFrame.IsTracked(hand))
        {
            if (active && lastT is long last && timeMs - last > config.LostGraceMs) Release();
            // The pinch recognizer is not fed: it keeps its last state.
            return new StickState(active, anchor, active ? drag : Vec3.Zero, Vec3.Zero);
        }
        long dt = lastT is long prev ? timeMs - prev : 0L;
        lastT = timeMs;
        bool wasPinching = pinch.Pinching;
        bool pinching = pinch.Update(hand);
        float d = PinchRecognizer.Distance(hand)!.Value;
        Vec3 point = HandFrame.PinchPoint(hand)!.Value;

        if (!pinching)
        {
            active = false;
            mustOpen = false;
            anchor = null;
            drag = Vec3.Zero;
        }
        else if (!wasPinching && !mustOpen && !active)
        {
            active = true;
            anchor = point;
            drag = Vec3.Zero;
            lastGap = d;
            opening = 0f;
            frozenMs = 0L;
        }
        else if (active && dt > 0)
        {
            float seconds = dt / 1000f;
            opening += ((d - lastGap) / seconds - opening) * Blend(12f, dt);
            lastGap = d;
            if (opening > config.OpeningFreezeSpeed) frozenMs += dt;
            else frozenMs = 0L;
            if (frozenMs == 0L || frozenMs >= config.OpeningFreezeMs)
            {
                Vec3 change = point - anchor!.Value - drag;
                float speed = change.Length * config.SmoothingHz * 2f * MathF.PI;
                drag += change * Blend(config.SmoothingHz + config.SmoothingSpeedGain * speed, dt);
            }
        }

        if (!active) return StickState.Inactive;
        Vec3 local = (frame ?? Pose3.Identity).Rotation.Inverse().Rotate(drag);
        var axes = new Vec3(
            Shape(local.X, MathF.Max(config.DeadZoneM, config.CrossConeX * MathF.Abs(local.Y)), config.TravelM),
            Shape(local.Y, MathF.Max(config.DeadZoneM, config.CrossConeY * MathF.Abs(local.X)), config.TravelM),
            Shape(local.Z, config.DeadZoneM, config.TravelM));
        return new StickState(true, anchor, drag, axes);
    }

    /// <summary>
    /// Lets go of the stick (for example when the app pauses). If the hand still pinches, a new stick starts only after
    /// that pinch has ended.
    /// </summary>
    public void Release()
    {
        active = false;
        anchor = null;
        drag = Vec3.Zero;
        mustOpen = pinch.Pinching;
    }

    /// <summary>The smoothing factor for a cut-off of <paramref name="hz"/> over <paramref name="dtMs"/> milliseconds: <c>1 - exp(-2 PI hz dt)</c>.</summary>
    public static float Blend(float hz, long dtMs) => 1f - MathF.Exp(-2f * MathF.PI * hz * dtMs / 1000f);

    /// <summary>
    /// <paramref name="v"/> mapped to -1..1: 0 inside <paramref name="dead"/>, 1 at <paramref name="travel"/>, linear
    /// in between (<c>sign(v) * clamp((|v| - dead) / max(travel - dead, 0.01), 0, 1)</c>).
    /// </summary>
    public static float Shape(float v, float dead, float travel) =>
        MathF.Sign(v) * Math.Clamp((MathF.Abs(v) - dead) / MathF.Max(travel - dead, 0.01f), 0f, 1f);
}
