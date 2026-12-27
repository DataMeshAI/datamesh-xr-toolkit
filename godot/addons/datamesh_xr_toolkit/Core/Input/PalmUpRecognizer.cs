// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// Tuning for <see cref="PalmUpRecognizer"/>. The defaults (palm toward the user, fingers open, about 0.3 s to show,
/// about 0.5 s of grace before hiding) are starting points; tune them on your device.
/// </summary>
/// <param name="FacingAngleDeg">The palm faces the user when its normal is within this angle of the direction to the eye.</param>
/// <param name="HideAngleDeg">Once shown, the palm counts as facing up to this wider angle (hysteresis: no flicker at the edge).</param>
/// <param name="OpenDistanceM">Fingers are open when the index, middle and ring tips are on average this far from the palm.</param>
/// <param name="DwellMs">The pose must hold this long before the recognizer reports it. A longer dwell lowers the chance of clashing with a system palm gesture.</param>
/// <param name="GraceMs">Once shown, the pose may fail this long before the recognizer hides it.</param>
public sealed record PalmUpConfig(
    float FacingAngleDeg = 45f,
    float HideAngleDeg = 60f,
    float OpenDistanceM = 0.07f,
    long DwellMs = 300L,
    long GraceMs = 500L);

/// <summary>The palm-up result. <c>default</c> is <see cref="Hidden"/>.</summary>
/// <param name="Shown">Whether a palm is up.</param>
/// <param name="Side">The hand whose palm is up.</param>
/// <param name="Palm">That hand's PALM pose (the last good one while in grace).</param>
public readonly record struct PalmUpState(bool Shown = false, HandSide? Side = null, Pose3? Palm = null)
{
    /// <summary>No palm up.</summary>
    public static readonly PalmUpState Hidden = new();
}

/// <summary>
/// "Palm up", the hand-menu gesture: a hand held open with the palm toward the user's eye for
/// <see cref="PalmUpConfig.DwellMs"/>. It stays shown until the pose fails for <see cref="PalmUpConfig.GraceMs"/>. While
/// one hand shows, the other cannot take over. Feed it every frame (the clock is <see cref="HandsFrame.TimeMs"/>); with
/// no head pose nothing qualifies.
/// <para>Adapted from MRTK3's <c>HandConstraintPalmUp</c> (palm-normal-to-camera angle and a flat, open hand
/// requirement), with a dwell and a grace period added.</para>
/// </summary>
public sealed class PalmUpRecognizer
{
    private static readonly IReadOnlySet<HandSide> BothSides = new HashSet<HandSide> { HandSide.Left, HandSide.Right };
    private static readonly HandSide[] SideOrder = { HandSide.Left, HandSide.Right };

    private readonly PalmUpConfig config;
    private HandSide? shownSide;
    private Pose3? lastPalm;
    private long lastGoodMs;
    private HandSide? candidate;
    private long candidateSinceMs;

    /// <summary>A recognizer with <paramref name="config"/> (default <see cref="PalmUpConfig"/>).</summary>
    public PalmUpRecognizer(PalmUpConfig? config = null) => this.config = config ?? new PalmUpConfig();

    /// <summary>
    /// The hands that may show the palm-up result. Both by default. Limiting it to one hand (for example the
    /// non-dominant one) lowers the chance of clashing with a system palm gesture made with the other hand. A side
    /// removed while shown hides at the next <see cref="Update"/>.
    /// </summary>
    public IReadOnlySet<HandSide> Sides { get; set; } = BothSides;

    /// <summary>
    /// When above 0: a hand whose thumb and index tips are closer than this (metres) does not count as palm up, and a
    /// shown palm hides at once when its hand pinches. Android XR and other headsets use a palm toward the user plus a
    /// pinch as a system gesture; this keeps the hand menu out of its way. 0 (the default) turns the check off. A value
    /// near <see cref="PinchConfig.ReleaseM"/> (0.035) is a starting point.
    /// </summary>
    public float PinchSuppressM { get; set; }

    /// <summary>The current result, without feeding a new frame.</summary>
    public PalmUpState State => shownSide is HandSide s ? new PalmUpState(true, s, lastPalm) : PalmUpState.Hidden;

    /// <summary>Feeds <paramref name="frame"/> and returns the result after it.</summary>
    public PalmUpState Update(HandsFrame frame)
    {
        long t = frame.TimeMs;
        Pose3? head = frame.Head;
        if (shownSide is HandSide side)
        {
            HandFrame? hand = frame.Hand(side);
            if (!Sides.Contains(side) || Pinching(hand)) { shownSide = null; lastPalm = null; candidate = null; return State; }
            Pose3? palm = PalmIfUp(hand, head, config.HideAngleDeg);
            if (palm != null)
            {
                lastPalm = palm; lastGoodMs = t;
                return State;
            }
            if (hand != null && hand.Tracked && hand[HandJoint.Palm] is Pose3 p) lastPalm = p;
            if (t - lastGoodMs < config.GraceMs) return State;
            shownSide = null; lastPalm = null; candidate = null;
        }
        // Not shown: dwell on one qualifying hand, preferring the one already dwelling.
        HandSide? next = null;
        if (candidate is HandSide c && Qualifies(frame, c, head)) next = c;
        else
        {
            for (int i = 0; i < SideOrder.Length; i++)
            {
                HandSide s = SideOrder[i];
                if (s != candidate && Qualifies(frame, s, head)) { next = s; break; }
            }
        }
        if (next != candidate) { candidate = next; candidateSinceMs = t; }
        if (next is HandSide n && t - candidateSinceMs >= config.DwellMs)
        {
            shownSide = n; lastGoodMs = t; lastPalm = frame.Hand(n)?[HandJoint.Palm];
        }
        return State;
    }

    /// <summary>Forgets everything (hidden, no dwell in progress).</summary>
    public void Reset() { shownSide = null; lastPalm = null; candidate = null; }

    private bool Qualifies(HandsFrame frame, HandSide side, Pose3? head) =>
        Sides.Contains(side) && PalmIfUp(frame.Hand(side), head, config.FacingAngleDeg) != null;

    private Pose3? PalmIfUp(HandFrame? hand, Pose3? head, float maxAngleDeg)
    {
        if (hand == null || !hand.Tracked || head is not Pose3 h) return null;
        if (hand[HandJoint.Palm] is not Pose3 palm) return null;
        if (!FingersOpen(hand, palm.Position) || Pinching(hand)) return null;
        return PalmFacingAngleDeg(palm, h.Position) < maxAngleDeg ? palm : null;
    }

    private bool Pinching(HandFrame? hand)
    {
        if (PinchSuppressM <= 0f || hand == null || !hand.Tracked) return false;
        if (hand[HandJoint.ThumbTip] is not Pose3 thumb || hand[HandJoint.IndexTip] is not Pose3 index) return false;
        return thumb.Position.DistanceTo(index.Position) < PinchSuppressM;
    }

    private bool FingersOpen(HandFrame hand, Vec3 palm)
    {
        if (hand[HandJoint.IndexTip] is not Pose3 a || hand[HandJoint.MiddleTip] is not Pose3 b || hand[HandJoint.RingTip] is not Pose3 c)
            return false;
        // Summed in double, as the Kotlin implementation does.
        double sum = (double)a.Position.DistanceTo(palm) + b.Position.DistanceTo(palm) + c.Position.DistanceTo(palm);
        return sum / 3 > config.OpenDistanceM;
    }

    /// <summary>The palm normal: -Y of the PALM joint (OpenXR joint axes, see <see cref="HandFrame"/>).</summary>
    public static Vec3 PalmNormal(Pose3 palm) => -palm.Up;

    /// <summary>Degrees between the palm normal and the direction from the palm to <paramref name="eye"/>: 0 = palm squarely toward the eye.</summary>
    public static float PalmFacingAngleDeg(Pose3 palm, Vec3 eye)
    {
        Vec3 toEye = (eye - palm.Position).Normalized();
        float cos = Math.Clamp(PalmNormal(palm).Dot(toEye), -1f, 1f);
        return KMath.Deg(KMath.Acos(cos));
    }
}
