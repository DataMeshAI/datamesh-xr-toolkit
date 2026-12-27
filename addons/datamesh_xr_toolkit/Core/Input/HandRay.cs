// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// Tuning for <see cref="HandRay"/>. The ray starts at the index knuckle and points away from a pivot near the
/// shoulder. The pivot is placed in the HEAD frame (x right, y up, -z ahead, metres) and moves a little with the hand,
/// after MRTK3's hand ray: <c>x = clamp(PivotBaseX + PivotGainX * hand.x, PivotMinX, PivotMaxX)</c> (mirrored for the
/// left hand), <c>y = clamp(PivotBaseY + min(PivotGainY * hand.y, 0), PivotMinY, PivotMaxY)</c>,
/// <c>z = -PivotAheadM</c>. Defaults are MRTK3's; tune them on your device.
/// </summary>
/// <param name="PivotBaseX">The pivot's sideways offset before the hand's contribution (right hand), metres.</param>
/// <param name="PivotGainX">How much of the hand's sideways position the pivot follows.</param>
/// <param name="PivotMinX">The pivot's least sideways offset (right hand), metres.</param>
/// <param name="PivotMaxX">The pivot's greatest sideways offset (right hand), metres.</param>
/// <param name="PivotBaseY">The pivot's height below the eye before the hand's contribution, metres (negative = below).</param>
/// <param name="PivotGainY">How much of the hand's height below the eye the pivot follows.</param>
/// <param name="PivotMinY">The pivot's lowest height, metres.</param>
/// <param name="PivotMaxY">The pivot's highest height, metres.</param>
/// <param name="PivotAheadM">How far ahead of the eye the pivot sits, metres.</param>
/// <param name="PalmTowardHeadMax">No ray while the palm faces the user more than this (dot of the palm normal and the
/// head's backward direction; negative disables the check). Keeps the palm-up hand (the hand menu) from pointing.</param>
/// <param name="PalmUpMax">No ray while the palm faces up more than this (dot with world up; negative disables the check).</param>
/// <param name="SmoothingHalfLifeMs">How quickly the smoothed ray follows the hand: after this long it has moved half of
/// the way. 0 turns smoothing off.</param>
public sealed record HandRayConfig(
    float PivotBaseX = 0.03f,
    float PivotGainX = 0.65f,
    float PivotMinX = 0.08f,
    float PivotMaxX = 0.15f,
    float PivotBaseY = -0.1f,
    float PivotGainY = 0.65f,
    float PivotMinY = -0.6f,
    float PivotMaxY = -0.2f,
    float PivotAheadM = 0.08f,
    float PalmTowardHeadMax = 0.5f,
    float PalmUpMax = 0.8f,
    long SmoothingHalfLifeMs = 10L);

/// <summary>
/// A far-pointing ray for one hand (use one instance per hand): from the index knuckle, along the line from an
/// estimated shoulder pivot through the knuckle, so it stays steady while the fingers pinch. <see cref="Update"/>
/// smooths it over time (<see cref="HandRayConfig.SmoothingHalfLifeMs"/>); <see cref="Compute"/> is the raw, stateless
/// ray. Follows MRTK3's hand ray (knuckle origin, dynamic shoulder pivot, hidden while the palm faces the eye or up).
/// </summary>
public sealed class HandRay
{
    private static readonly HandRayConfig DefaultConfig = new();
    private readonly HandRayConfig config;
    private Vec3? origin;
    private Vec3? direction;
    private long lastMs;

    /// <summary>A hand ray with <paramref name="config"/> (default <see cref="HandRayConfig"/>).</summary>
    public HandRay(HandRayConfig? config = null) => this.config = config ?? DefaultConfig;

    /// <summary>The smoothed ray after the latest <see cref="Update"/>, or null.</summary>
    public Ray3? Ray { get; private set; }

    /// <summary>
    /// Feeds <paramref name="hand"/> and the <paramref name="head"/> pose at <paramref name="timeMs"/> and returns the
    /// smoothed ray, or null when the hand is untracked, there is no head pose, or the palm faces the eye or up (then
    /// the smoothing restarts).
    /// </summary>
    public Ray3? Update(HandFrame? hand, Pose3? head, long timeMs)
    {
        if (Compute(hand, head, config) is not Ray3 raw) { Reset(); return null; }
        if (origin is not Vec3 o || direction is not Vec3 d || config.SmoothingHalfLifeMs <= 0)
        {
            origin = raw.Origin; direction = raw.Direction;
        }
        else
        {
            long dt = Math.Clamp(timeMs - lastMs, 0L, 200L);
            float keep = (float)Math.Pow(0.5, (double)dt / config.SmoothingHalfLifeMs);
            origin = raw.Origin + (o - raw.Origin) * keep;
            Vec3 blended = (raw.Direction + (d - raw.Direction) * keep).Normalized();
            direction = blended == Vec3.Zero ? raw.Direction : blended;
        }
        lastMs = timeMs;
        Ray3 ray = new(origin.Value, direction.Value);
        Ray = ray;
        return ray;
    }

    /// <summary>Forgets the smoothing state.</summary>
    public void Reset() { origin = null; direction = null; Ray = null; }

    /// <summary>The ray's origin for <paramref name="hand"/>: the index knuckle (INDEX_PROXIMAL), else the palm, or null when untracked.</summary>
    public static Vec3? Origin(HandFrame? hand)
    {
        if (hand == null || !hand.Tracked) return null;
        return (hand[HandJoint.IndexProximal] ?? hand[HandJoint.Palm])?.Position;
    }

    /// <summary>The shoulder pivot (tracking space) for <paramref name="side"/>'s hand with its knuckle at <paramref name="origin"/>, given the <paramref name="head"/> pose.</summary>
    public static Vec3 Pivot(Vec3 origin, Pose3 head, HandSide side, HandRayConfig? config = null)
    {
        HandRayConfig c = config ?? DefaultConfig;
        Vec3 h = head.InverseTransformPoint(origin);
        float y = Clamp(c.PivotBaseY + MathF.Min(c.PivotGainY * h.Y, 0f), c.PivotMinY, c.PivotMaxY);
        float x = side == HandSide.Right
            ? Clamp(c.PivotBaseX + c.PivotGainX * h.X, c.PivotMinX, c.PivotMaxX)
            : Clamp(-c.PivotBaseX + c.PivotGainX * h.X, -c.PivotMaxX, -c.PivotMinX);
        return head.TransformPoint(new Vec3(x, y, -c.PivotAheadM));
    }

    /// <summary>
    /// Whether <paramref name="hand"/>'s palm is turned so that it should not point: facing back toward the
    /// <paramref name="head"/> or facing up, beyond <see cref="HandRayConfig.PalmTowardHeadMax"/> /
    /// <see cref="HandRayConfig.PalmUpMax"/>. False when the palm joint is missing.
    /// </summary>
    public static bool PalmBlocks(HandFrame hand, Pose3 head, HandRayConfig? config = null)
    {
        HandRayConfig c = config ?? DefaultConfig;
        if (hand[HandJoint.Palm] is not Pose3 palm) return false;
        Vec3 normal = -palm.Up; // the palm faces -Y of the PALM joint (see Hands.cs)
        if (c.PalmTowardHeadMax >= 0f && normal.Dot(-head.Forward) > c.PalmTowardHeadMax) return true;
        if (c.PalmUpMax >= 0f && normal.Dot(Vec3.Up) > c.PalmUpMax) return true;
        return false;
    }

    /// <summary>The raw (unsmoothed) ray for <paramref name="hand"/> given the <paramref name="head"/> pose, or null (see <see cref="Update"/>).</summary>
    public static Ray3? Compute(HandFrame? hand, Pose3? head, HandRayConfig? config = null)
    {
        HandRayConfig c = config ?? DefaultConfig;
        if (Origin(hand) is not Vec3 o) return null;
        if (head is not Pose3 h || PalmBlocks(hand!, h, c)) return null;
        Vec3 d = (o - Pivot(o, h, hand!.Side, c)).Normalized();
        if (d == Vec3.Zero) return null;
        return new Ray3(o, d);
    }

    /// <summary>Clamps <paramref name="v"/> without throwing for an empty range (the lower bound wins).</summary>
    private static float Clamp(float v, float min, float max) => v < min ? min : v > max ? max : v;
}
