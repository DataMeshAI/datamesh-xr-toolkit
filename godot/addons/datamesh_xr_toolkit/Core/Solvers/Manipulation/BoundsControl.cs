// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>What dragging a <see cref="BoundsHandle"/> does.</summary>
public enum BoundsHandleKind
{
    /// <summary>A corner: drag away from or toward the centre to scale uniformly about the centre.</summary>
    Scale,

    /// <summary>The middle of an edge: drag around the edge's axis to turn the object about its centre.</summary>
    Rotate,
}

/// <summary>One handle of a <see cref="BoundsControl"/>, in tracking space.</summary>
/// <param name="Index">A stable number for the handle: 0..7 for the corners (see <see cref="OrientedBox.Corners"/>),
/// 8..19 for the edges (four along the local x axis, then y, then z).</param>
/// <param name="Kind">What dragging it does.</param>
/// <param name="Position">Where it is drawn and grabbed.</param>
/// <param name="Axis">For <see cref="BoundsHandleKind.Rotate"/>, the axis it turns about (the edge's direction, unit
/// length); for <see cref="BoundsHandleKind.Scale"/>, the direction from the centre to the corner.</param>
public readonly record struct BoundsHandle(int Index, BoundsHandleKind Kind, Vec3 Position, Vec3 Axis);

/// <summary>Tuning for <see cref="BoundsControl"/>. Starting points to tune on a device.</summary>
/// <param name="NearRadiusM">A pinch within this distance of a handle grabs it, metres; capped for a small object (see <see cref="BoundsControl.NearRadius"/>).</param>
/// <param name="FarRadiusM">A hand ray passing within this distance of a handle grabs it, metres; capped as NearRadiusM is (see <see cref="BoundsControl.FarRadius"/>).</param>
/// <param name="ScaleHandles">Whether the corner (scale) handles are offered.</param>
/// <param name="RotateHandles">Whether the edge (rotate) handles are offered.</param>
public sealed record BoundsControlConfig(
    float NearRadiusM = 0.03f,
    float FarRadiusM = 0.05f,
    bool ScaleHandles = true,
    bool RotateHandles = true);

/// <summary>
/// A bounding box with handles around an object: corner handles scale it, edge handles turn it.
/// <see cref="Handles(OrientedBox, ManipulationConstraints?)"/> lists them for drawing, <c>HitTest</c> finds the one a
/// pinch or ray grabs, and <see cref="Begin"/> / <see cref="Drag"/> / <see cref="End"/> run a drag. The object's
/// <see cref="ManipulationConstraints"/> apply: no scale handles without <c>AllowScale</c>, no rotate handles without
/// <c>AllowRotate</c>, and with <c>KeepUpright</c> only the vertical edges turn it.
/// <para>Pure state; <see cref="ObjectManipulator"/> drives it from hands when its <c>Bounds</c> is set and
/// <see cref="Visible"/>.</para>
/// </summary>
public sealed class BoundsControl
{
    private const int HandleCount = 20;
    private static readonly ManipulationConstraints Unconstrained = new();
    private static readonly BoundsControlConfig DefaultConfig = new();

    private Vec3 startPoint = Vec3.Zero;
    private ManipulationTransform start = new();

    /// <summary>A bounds control with the handle sizes and choice in <paramref name="config"/> (the defaults when null).</summary>
    public BoundsControl(BoundsControlConfig? config = null) => Config = config ?? DefaultConfig;

    /// <summary>The handle sizes and which handles are offered.</summary>
    public BoundsControlConfig Config { get; set; }

    /// <summary>Whether the handles are shown and can be grabbed (an app bar's Adjust turns this on).</summary>
    public bool Visible { get; set; }

    /// <summary>The handle being dragged, or null.</summary>
    public BoundsHandle? Active { get; private set; }

    /// <summary>The handles around <paramref name="box"/> allowed by <paramref name="constraints"/> and <see cref="Config"/>.</summary>
    public IReadOnlyList<BoundsHandle> Handles(OrientedBox box, ManipulationConstraints? constraints = null) =>
        Handles(box, Config, constraints ?? Unconstrained);

    /// <summary>
    /// The handle within reach of a pinch at <paramref name="point"/> (within <see cref="NearRadius"/> of it), nearest
    /// first, or null.
    /// </summary>
    public BoundsHandle? HitTest(OrientedBox box, Vec3 point, ManipulationConstraints? constraints = null)
    {
        ManipulationConstraints c = constraints ?? Unconstrained;
        float r = NearRadius(box);
        BoundsHandle? best = null;
        float bestD = 0f;
        for (int i = 0; i < HandleCount; i++)
        {
            if (!TryHandle(box, Config, c, i, out BoundsHandle h)) continue;
            float d = h.Position.DistanceTo(point);
            if (d > r) continue;
            if (best == null || d < bestD) { best = h; bestD = d; }
        }
        return best;
    }

    /// <summary>
    /// The handle <paramref name="ray"/> passes nearest, within <see cref="FarRadius"/> of it, and how far along the
    /// ray it is; or null. Handles about as near the ray (within a fifth of the radius, such as a flat box's front and
    /// back corners seen face on) go to the one nearer along the ray. So the handle drawn under the ray is the one
    /// grabbed, even where another handle's reach overlaps it.
    /// </summary>
    public (BoundsHandle Handle, float DistanceM)? HitTest(OrientedBox box, Ray3 ray, ManipulationConstraints? constraints = null)
    {
        ManipulationConstraints c = constraints ?? Unconstrained;
        float r = FarRadius(box);
        // First the nearest miss distance, then the nearest along the ray among the ties.
        float nearest = float.MaxValue;
        for (int i = 0; i < HandleCount; i++)
        {
            if (!TryHandle(box, Config, c, i, out BoundsHandle h)) continue;
            float t = (h.Position - ray.Origin).Dot(ray.Direction);
            float d = ray.At(t).DistanceTo(h.Position);
            if (t < 0f || d > r) continue;
            if (d < nearest) nearest = d;
        }
        if (nearest == float.MaxValue) return null;
        (BoundsHandle Handle, float DistanceM)? best = null;
        for (int i = 0; i < HandleCount; i++)
        {
            if (!TryHandle(box, Config, c, i, out BoundsHandle h)) continue;
            float t = (h.Position - ray.Origin).Dot(ray.Direction);
            float d = ray.At(t).DistanceTo(h.Position);
            if (t < 0f || d > r || d > nearest + r * TieFraction) continue;
            if (best == null || t < best.Value.DistanceM) best = (h, t);
        }
        return best;
    }

    /// <summary>
    /// How near a pinch must come to a handle of <paramref name="box"/> to grab it, metres:
    /// <see cref="BoundsControlConfig.NearRadiusM"/>, but no more than <see cref="MaxRadiusFraction"/> of the box's
    /// middle side, so a small object can still be grabbed between its handles. Draw a handle's reach with this.
    /// </summary>
    public float NearRadius(OrientedBox box) => Reach(box, Config.NearRadiusM);

    /// <summary>
    /// How near a hand ray must pass a handle of <paramref name="box"/> to grab it, metres:
    /// <see cref="BoundsControlConfig.FarRadiusM"/>, capped as <see cref="NearRadius"/> is.
    /// </summary>
    public float FarRadius(OrientedBox box) => Reach(box, Config.FarRadiusM);

    /// <summary>
    /// A handle's reach is at most this fraction of the object's middle side (the second longest of its three sides;
    /// the shorter of the two for a flat card), so that at any scale the object's middle is out of every handle's reach
    /// and can be grabbed itself.
    /// </summary>
    public const float MaxRadiusFraction = 0.4f;

    /// <summary>Handles within this fraction of the radius of the nearest one to the ray count as a tie.</summary>
    private const float TieFraction = 0.2f;

    private static float Reach(OrientedBox box, float radiusM)
    {
        Vec3 e = box.HalfExtents;
        float a = e.X, b = e.Y, c = e.Z;
        float middle = MathF.Max(MathF.Min(a, b), MathF.Min(MathF.Max(a, b), c)) * 2f;
        return MathF.Min(radiusM, middle * MaxRadiusFraction);
    }

    /// <summary>Starts dragging <paramref name="handle"/>, grabbed at <paramref name="point"/>, with the object at <paramref name="transform"/>.</summary>
    public void Begin(BoundsHandle handle, Vec3 point, ManipulationTransform transform)
    {
        Active = handle;
        startPoint = point;
        start = transform;
    }

    /// <summary>
    /// The object's transform with the grab point now at <paramref name="point"/>, or the start transform when nothing
    /// is being dragged.
    /// </summary>
    public ManipulationTransform Drag(Vec3 point, ManipulationConstraints? constraints = null)
    {
        if (Active is not BoundsHandle h) return start;
        if (h.Kind == BoundsHandleKind.Scale)
        {
            float scale = ScaleDrag(start.Pose.Position, startPoint, point, start.Scale, constraints);
            return start with { Scale = scale };
        }
        Quat turn = RotateDrag(start.Pose.Position, h.Axis, startPoint, point);
        return start with { Pose = new Pose3(start.Pose.Position, ManipulationMath.Normalize(turn * start.Pose.Rotation)) };
    }

    /// <summary>Ends the drag.</summary>
    public void End() => Active = null;

    /// <summary>The handles around <paramref name="box"/>: the corners, then the edge midpoints, filtered by <paramref name="config"/> and <paramref name="constraints"/>.</summary>
    public static IReadOnlyList<BoundsHandle> Handles(OrientedBox box, BoundsControlConfig config, ManipulationConstraints constraints)
    {
        var list = new List<BoundsHandle>(HandleCount);
        for (int i = 0; i < HandleCount; i++)
        {
            if (TryHandle(box, config, constraints, i, out BoundsHandle h)) list.Add(h);
        }
        return list;
    }

    /// <summary>
    /// The scale after dragging a corner from <paramref name="from"/> to <paramref name="to"/>:
    /// <paramref name="startScale"/> times the ratio of their distances from <paramref name="centre"/>, clamped by
    /// <paramref name="constraints"/>.
    /// </summary>
    public static float ScaleDrag(Vec3 centre, Vec3 from, Vec3 to, float startScale, ManipulationConstraints? constraints = null)
    {
        float d0 = from.DistanceTo(centre);
        if (d0 < 1e-4f) return startScale;
        return ManipulationMath.ClampScale(startScale * to.DistanceTo(centre) / d0, constraints ?? Unconstrained);
    }

    /// <summary>
    /// The turn about <paramref name="axis"/> (through <paramref name="centre"/>) that takes the direction toward
    /// <paramref name="from"/> to the direction toward <paramref name="to"/>, both seen along the axis.
    /// </summary>
    public static Quat RotateDrag(Vec3 centre, Vec3 axis, Vec3 from, Vec3 to)
    {
        Vec3 n = axis.Normalized();
        Vec3 fa = from - centre, fb = to - centre;
        Vec3 a = fa - n * fa.Dot(n);
        Vec3 b = fb - n * fb.Dot(n);
        if (a.Length < 1e-4f || b.Length < 1e-4f) return Quat.Identity;
        float angle = KMath.Atan2(a.Cross(b).Dot(n), a.Dot(b));
        return Quat.AxisAngle(n, angle);
    }

    /// <summary>Handle <paramref name="index"/> (0..19) around <paramref name="box"/>, or false when it is not offered.</summary>
    private static bool TryHandle(OrientedBox box, BoundsControlConfig config, ManipulationConstraints constraints, int index, out BoundsHandle handle)
    {
        handle = default;
        if (index < 8)
        {
            if (!config.ScaleHandles || !constraints.AllowScale) return false;
            Vec3 p = box.Pose.TransformPoint(box.CornerLocal(index));
            handle = new BoundsHandle(index, BoundsHandleKind.Scale, p, (p - box.Centre).Normalized());
            return true;
        }
        if (!config.RotateHandles || !constraints.AllowRotate) return false;
        int axis = (index - 8) / 4, k = (index - 8) % 4;
        // KeepUpright: only the edges along local y (vertical while the object is upright) turn it.
        if (constraints.KeepUpright && axis != 1) return false;
        Vec3 e = box.HalfExtents;
        float s1 = (k & 1) != 0 ? 1f : -1f;
        float s2 = (k & 2) != 0 ? 1f : -1f;
        Vec3 local = axis switch
        {
            0 => new Vec3(0f, s1 * e.Y, s2 * e.Z),
            1 => new Vec3(s1 * e.X, 0f, s2 * e.Z),
            _ => new Vec3(s1 * e.X, s2 * e.Y, 0f),
        };
        Vec3 dir = axis switch { 0 => Vec3.Right, 1 => Vec3.Up, _ => new Vec3(0f, 0f, 1f) };
        Vec3 worldAxis = constraints.KeepUpright ? Vec3.Up : box.Pose.Rotation.Rotate(dir);
        handle = new BoundsHandle(index, BoundsHandleKind.Rotate, box.Pose.TransformPoint(local), worldAxis);
        return true;
    }
}
