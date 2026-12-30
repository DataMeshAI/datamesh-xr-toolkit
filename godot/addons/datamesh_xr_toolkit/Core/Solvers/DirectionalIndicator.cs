// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>Thresholds for <see cref="DirectionalIndicator"/>. Starting points to tune on a device.</summary>
/// <param name="HalfFovHorizontalDeg">The target counts as out of view beyond this far left or right of the gaze, degrees.</param>
/// <param name="HalfFovVerticalDeg">The target counts as out of view beyond this far above or below the gaze, degrees.</param>
/// <param name="HysteresisDeg">Once out of view, the target must come this far back inside the limits to count as in
/// view again, so the arrow does not flicker at the edge, degrees.</param>
/// <param name="EdgeInset">The arrow sits this fraction of the way in from the view edge (0 = on the edge).</param>
public sealed record DirectionalIndicatorConfig(
    float HalfFovHorizontalDeg = CardPlacement.OffViewYawDeg,
    float HalfFovVerticalDeg = CardPlacement.OffViewPitchDeg,
    float HysteresisDeg = 3f,
    float EdgeInset = 0.1f);

/// <summary>
/// Where an edge-of-view arrow goes. Coordinates are normalised over the view: x from -1 (left edge) to 1 (right edge),
/// y from -1 (bottom) to 1 (top), centre 0.
/// </summary>
/// <param name="OutOfView">Whether the target is out of view (with hysteresis): show the arrow only while true.</param>
/// <param name="X">The arrow's horizontal position, -1 .. 1, right positive.</param>
/// <param name="Y">The arrow's vertical position, -1 .. 1, up positive.</param>
/// <param name="RotationDeg">The direction the arrow points, degrees counter-clockwise from pointing right (90 = up).</param>
/// <param name="Offset">The target's angular offset from the gaze, in the head's frame.</param>
public readonly record struct IndicatorState(bool OutOfView, float X, float Y, float RotationDeg, CardPlacement.Offset Offset);

/// <summary>
/// An edge-of-view arrow toward a target the wearer cannot see, like MRTK3's DirectionalIndicator: whether the target is
/// outside the view cone, where on the view edge the arrow goes, and which way it points.
/// </summary>
/// <remarks>
/// Angles are measured in the head's own frame, so the arrow follows head roll (it is drawn head-locked). A target
/// behind the wearer keeps the arrow on the side it was last on until the target comes round again, so it does not
/// flip from edge to edge near 180 degrees. Pure maths: call <see cref="Update"/> once per frame with the head pose
/// and the target position, both in the same space.
/// </remarks>
public sealed class DirectionalIndicator
{
    /// <summary>Beyond this yaw (degrees) the target counts as behind, where the arrow keeps its last side.</summary>
    public const float BehindDeg = 150f;

    private bool outOfView;
    private float side;

    /// <summary>An indicator with <paramref name="config"/> (the defaults when null).</summary>
    public DirectionalIndicator(DirectionalIndicatorConfig? config = null) => Config = config ?? new DirectionalIndicatorConfig();

    /// <summary>The thresholds.</summary>
    public DirectionalIndicatorConfig Config { get; set; }

    /// <summary>The arrow for a target at <paramref name="target"/> seen from <paramref name="head"/>.</summary>
    public IndicatorState Update(Pose3 head, Vec3 target)
    {
        CardPlacement.Offset offset = OffsetOf(head, target);
        DirectionalIndicatorConfig c = Config;
        outOfView = outOfView
            ? offset.OutOfView(c.HalfFovHorizontalDeg - c.HysteresisDeg, c.HalfFovVerticalDeg - c.HysteresisDeg)
            : offset.OutOfView(c.HalfFovHorizontalDeg, c.HalfFovVerticalDeg);
        // Behind the wearer the yaw jumps between +180 and -180 with tiny head motion: hold the last side there.
        bool behind = MathF.Abs(offset.Yaw) > BehindDeg;
        float yaw = behind && side != 0f ? side * MathF.Abs(offset.Yaw) : offset.Yaw;
        if (!behind && MathF.Abs(offset.Yaw) > 1e-3f) side = offset.Yaw > 0f ? 1f : -1f;
        return Edge(new CardPlacement.Offset(yaw, offset.Pitch), outOfView, c);
    }

    /// <summary>Forgets the hysteresis and the side memory.</summary>
    public void Reset()
    {
        outOfView = false;
        side = 0f;
    }

    /// <summary>The offset of <paramref name="target"/> from the gaze of <paramref name="head"/>, in the head's frame (yaw positive to the left, pitch up).</summary>
    public static CardPlacement.Offset OffsetOf(Pose3 head, Vec3 target) => CardPlacement.OffsetOf(head.InverseTransformPoint(target));

    /// <summary>
    /// The arrow for an <paramref name="offset"/>, placed on the view rectangle (inset by
    /// <see cref="DirectionalIndicatorConfig.EdgeInset"/>) in the direction of the target, with
    /// <paramref name="outOfView"/> passed through.
    /// </summary>
    public static IndicatorState Edge(CardPlacement.Offset offset, bool outOfView, DirectionalIndicatorConfig? config = null)
    {
        DirectionalIndicatorConfig c = config ?? Defaults;
        // Screen direction: yaw is positive to the left, so right is -yaw. Normalised so the view is a unit square.
        float sx = -offset.Yaw / MathF.Max(c.HalfFovHorizontalDeg, 1e-3f);
        float sy = offset.Pitch / MathF.Max(c.HalfFovVerticalDeg, 1e-3f);
        if (MathF.Abs(sx) < 1e-6f && MathF.Abs(sy) < 1e-6f) sy = -1f;
        float m = MathF.Max(MathF.Abs(sx), MathF.Abs(sy));
        float reach = Math.Clamp(1f - c.EdgeInset, 0f, 1f) / m;
        sx *= reach;
        sy *= reach;
        return new IndicatorState(outOfView, sx, sy, KMath.Deg(KMath.Atan2(sy, sx)), offset);
    }

    private static readonly DirectionalIndicatorConfig Defaults = new();
}
