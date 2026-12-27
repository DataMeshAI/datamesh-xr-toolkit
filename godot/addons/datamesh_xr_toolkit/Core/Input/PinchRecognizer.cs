// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;

namespace DataMesh.Xr.Input;

/// <summary>
/// Tuning for <see cref="PinchRecognizer"/>: a pinch starts when the thumb and index tips come within
/// <see cref="PinchM"/> and ends when they part beyond <see cref="ReleaseM"/>. The gap keeps a trembling pinch from
/// chattering.
/// </summary>
/// <param name="PinchM">Start distance, metres.</param>
/// <param name="ReleaseM">Release distance, metres; larger than <see cref="PinchM"/>.</param>
public sealed record PinchConfig(float PinchM = 0.02f, float ReleaseM = 0.035f);

/// <summary>
/// An optional adaptive release for <see cref="PinchRecognizer"/>: the pinch also ends when the fingers open
/// <see cref="OpenM"/> beyond the closest gap of this pinch, so a light pinch releases without opening wide. The limit
/// stays between <c>PinchM + MinAboveStartM</c> and <c>ReleaseM</c>.
/// </summary>
/// <param name="OpenM">How far beyond the closest gap the fingers must open to release, metres.</param>
/// <param name="MinAboveStartM">The release limit is never below the start distance plus this, metres.</param>
public sealed record AdaptivePinchRelease(float OpenM = 0.015f, float MinAboveStartM = 0.003f);

/// <summary>
/// Thumb-to-index pinch for one hand, with hysteresis and an optional adaptive release. Use one instance per hand. An
/// untracked or missing hand ends the pinch.
/// </summary>
public sealed class PinchRecognizer
{
    private readonly PinchConfig config;
    private readonly AdaptivePinchRelease? adaptive;

    /// <summary>A recognizer with <paramref name="config"/> (default <see cref="PinchConfig"/>) and an optional adaptive release (off when null).</summary>
    public PinchRecognizer(PinchConfig? config = null, AdaptivePinchRelease? adaptive = null)
    {
        this.config = config ?? new PinchConfig();
        this.adaptive = adaptive;
    }

    /// <summary>Whether the hand is pinching after the latest <see cref="Update"/>.</summary>
    public bool Pinching { get; private set; }

    /// <summary>The closest gap seen during the current pinch, metres (meaningful only while <see cref="Pinching"/>).</summary>
    internal float Closest { get; private set; }

    /// <summary>Feeds <paramref name="hand"/>'s latest frame and returns the pinch state after it.</summary>
    public bool Update(HandFrame? hand) => Step(Distance(hand), config, adaptive);

    /// <summary>One step with the gap <paramref name="gap"/> (null when not tracked) and the given thresholds.</summary>
    internal bool Step(float? gap, PinchConfig config, AdaptivePinchRelease? adaptive)
    {
        if (gap is not float d)
        {
            Pinching = false;
        }
        else if (!Pinching)
        {
            Pinching = d < config.PinchM;
            if (Pinching) Closest = d;
        }
        else
        {
            Closest = MathF.Min(Closest, d);
            // min/max rather than Math.Clamp, which throws when the lower bound is above the upper one.
            float limit = adaptive == null
                ? config.ReleaseM
                : MathF.Min(MathF.Max(Closest + adaptive.OpenM, config.PinchM + adaptive.MinAboveStartM), config.ReleaseM);
            Pinching = d <= limit;
        }
        return Pinching;
    }

    /// <summary>Thumb tip to index tip in metres (the pinch gap), or null when the hand is not tracked.</summary>
    public static float? Distance(HandFrame? hand)
    {
        if (!HandFrame.IsTracked(hand)) return null;
        return hand![HandJoint.ThumbTip]!.Value.Position.DistanceTo(hand[HandJoint.IndexTip]!.Value.Position);
    }
}
