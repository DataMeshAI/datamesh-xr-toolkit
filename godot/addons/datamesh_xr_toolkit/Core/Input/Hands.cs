// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using DataMesh.Xr.Geometry;

// Hand input. Everything downstream (recognizers, poke, the stick) reads HandsFrame only.
//
// Contract (as in the Kotlin toolkit and OpenXR XR_EXT_hand_tracking):
//  - Poses are in the tracking space (Godot: XROrigin3D space), metres, right-handed, +Y up, -Z ahead.
//  - For every joint +Z points from the fingertip back toward the wrist and +Y out of the back of the hand, so the
//    palm faces -Y of the PALM joint and the fingers point along -Z.
namespace DataMesh.Xr.Input;

/// <summary>Which hand.</summary>
public enum HandSide
{
    /// <summary>The user's left hand.</summary>
    Left,

    /// <summary>The user's right hand.</summary>
    Right,
}

/// <summary>The 26 hand joints, in OpenXR <c>XrHandJointEXT</c> order (the same order as Godot's <c>XRHandTracker.HandJoint</c>).</summary>
public enum HandJoint
{
    /// <summary>The centre of the palm.</summary>
    Palm,

    /// <summary>The wrist.</summary>
    Wrist,

    /// <summary>Thumb metacarpal.</summary>
    ThumbMetacarpal,

    /// <summary>Thumb proximal.</summary>
    ThumbProximal,

    /// <summary>Thumb distal.</summary>
    ThumbDistal,

    /// <summary>Thumb tip.</summary>
    ThumbTip,

    /// <summary>Index metacarpal.</summary>
    IndexMetacarpal,

    /// <summary>Index proximal.</summary>
    IndexProximal,

    /// <summary>Index intermediate.</summary>
    IndexIntermediate,

    /// <summary>Index distal.</summary>
    IndexDistal,

    /// <summary>Index tip: the poking fingertip.</summary>
    IndexTip,

    /// <summary>Middle metacarpal.</summary>
    MiddleMetacarpal,

    /// <summary>Middle proximal.</summary>
    MiddleProximal,

    /// <summary>Middle intermediate.</summary>
    MiddleIntermediate,

    /// <summary>Middle distal.</summary>
    MiddleDistal,

    /// <summary>Middle tip.</summary>
    MiddleTip,

    /// <summary>Ring metacarpal.</summary>
    RingMetacarpal,

    /// <summary>Ring proximal.</summary>
    RingProximal,

    /// <summary>Ring intermediate.</summary>
    RingIntermediate,

    /// <summary>Ring distal.</summary>
    RingDistal,

    /// <summary>Ring tip.</summary>
    RingTip,

    /// <summary>Little finger metacarpal.</summary>
    LittleMetacarpal,

    /// <summary>Little finger proximal.</summary>
    LittleProximal,

    /// <summary>Little finger intermediate.</summary>
    LittleIntermediate,

    /// <summary>Little finger distal.</summary>
    LittleDistal,

    /// <summary>Little finger tip.</summary>
    LittleTip,
}

/// <summary>
/// One hand at one moment. Equality compares <see cref="Joints"/> by reference (as for any record holding a
/// dictionary).
/// </summary>
/// <param name="Side">Which hand.</param>
/// <param name="Tracked">False means the joints are stale or absent.</param>
/// <param name="Joints">Joint poses in tracking space (see the axis contract above); a joint not reported is absent.</param>
public sealed record HandFrame(HandSide Side, bool Tracked, IReadOnlyDictionary<HandJoint, Pose3> Joints)
{
    /// <summary>The pose of <paramref name="joint"/>, or null when it is not reported.</summary>
    public Pose3? this[HandJoint joint] => Joints.TryGetValue(joint, out Pose3 p) ? p : null;

    /// <summary>
    /// Whether this hand is tracked in the sense of the shared spec: <see cref="Tracked"/> and both
    /// <see cref="HandJoint.ThumbTip"/> and <see cref="HandJoint.IndexTip"/> are present.
    /// </summary>
    public static bool IsTracked(HandFrame? hand) =>
        hand != null && hand.Tracked && hand.Joints.ContainsKey(HandJoint.ThumbTip) && hand.Joints.ContainsKey(HandJoint.IndexTip);

    /// <summary>The midpoint of the thumb and index tips (the pinch point), or null when the hand is not tracked.</summary>
    public static Vec3? PinchPoint(HandFrame? hand)
    {
        if (!IsTracked(hand)) return null;
        Vec3 a = hand![HandJoint.ThumbTip]!.Value.Position, b = hand[HandJoint.IndexTip]!.Value.Position;
        return (a + b) * 0.5f;
    }

    /// <summary>The index fingertip, or null when the hand is not tracked.</summary>
    public static Vec3? Tip(HandFrame? hand) => IsTracked(hand) ? hand![HandJoint.IndexTip]!.Value.Position : null;
}

/// <summary>Both hands and the head at one moment.</summary>
/// <param name="Left">The left hand, or null when never seen.</param>
/// <param name="Right">The right hand, or null when never seen.</param>
/// <param name="Head">The head pose in tracking space, or null when unknown.</param>
/// <param name="TimeMs">A monotonic clock in milliseconds (in Godot, <c>Time.GetTicksMsec()</c>).</param>
public sealed record HandsFrame(HandFrame? Left = null, HandFrame? Right = null, Pose3? Head = null, long TimeMs = 0L)
{
    /// <summary>No hands, no head, time 0.</summary>
    public static readonly HandsFrame Empty = new();

    /// <summary>The hand on <paramref name="side"/>.</summary>
    public HandFrame? Hand(HandSide side) => side == HandSide.Left ? Left : Right;

    /// <summary>Whether at least one hand is tracked.</summary>
    public bool AnyTracked => Left?.Tracked == true || Right?.Tracked == true;
}

/// <summary>A source of hand data, read once per frame (Kotlin's <c>HandSource</c>, without flows).</summary>
public interface IHandSource
{
    /// <summary>The latest hands and head.</summary>
    HandsFrame Frame { get; }
}
