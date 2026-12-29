// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>
/// Tuning for <see cref="ObjectManipulator"/>. Starting points to tune on a device. The nested configs are init
/// properties: <c>new ObjectManipulatorConfig { Constraints = new ManipulationConstraints(KeepUpright: true) }</c>.
/// </summary>
/// <param name="NearGrabM">A pinch that starts within this distance of the object's bounds grabs it near, metres.</param>
/// <param name="NearHoverM">A hand whose pinch point is within this distance of the bounds hovers it, metres.</param>
/// <param name="FarGrab">Whether a pinch while the hand ray points at the object grabs it from afar.</param>
/// <param name="FarDistanceGain">How much a far-grabbed object moves along the ray per metre the hand moves toward or
/// away from the eye.</param>
/// <param name="MinFarDistanceM">A far-grabbed object comes no nearer than this along the ray, metres.</param>
public sealed record ObjectManipulatorConfig(
    float NearGrabM = 0.03f,
    float NearHoverM = 0.08f,
    bool FarGrab = true,
    float FarDistanceGain = 2f,
    float MinFarDistanceM = 0.2f)
{
    /// <summary>What grabs may change (move, rotate, scale, keep upright, scale limits).</summary>
    public ManipulationConstraints Constraints { get; init; } = new();

    /// <summary>The pinch thresholds.</summary>
    public PinchConfig Pinch { get; init; } = new();

    /// <summary>The hand-ray pivot and smoothing.</summary>
    public HandRayConfig Ray { get; init; } = new();
}

/// <summary>
/// Smoothing of a grabbed object's motion (<see cref="ObjectManipulator.Smoothing"/>): a One-Euro filter (Casiez,
/// Roussel and Vogel, CHI 2012) on the object's position, rotation and scale. While the hands move slowly the cut-off
/// frequency is low and tracking jitter is filtered out; as they move faster it rises, so a quick move lags little.
/// Each channel's cut-off is <c>minCutoffHz + beta * speed</c>, with the speed itself low-passed at
/// <paramref name="DerivativeCutoffHz"/>. The filter runs on the frames' timestamps, so it behaves the same at any frame
/// rate. It also bridges short gaps in hand tracking: a holding hand that loses tracking for at most
/// <paramref name="TrackingGraceMs"/> keeps holding (its last grip is used). The defaults are starting points to tune on
/// a device; <see cref="ObjectManipulator.Smoothing"/> is null (no smoothing) unless you set it.
/// </summary>
/// <param name="PositionMinCutoffHz">The position's cut-off at rest, hertz. Lower is steadier and lags more.</param>
/// <param name="PositionBeta">How much the position's cut-off rises per metre per second of speed.</param>
/// <param name="RotationMinCutoffHz">The rotation's cut-off at rest, hertz.</param>
/// <param name="RotationBeta">How much the rotation's cut-off rises per radian per second.</param>
/// <param name="ScaleMinCutoffHz">The scale's cut-off at rest, hertz.</param>
/// <param name="ScaleBeta">How much the scale's cut-off rises per unit of relative scale change per second.</param>
/// <param name="DerivativeCutoffHz">The cut-off of the speed estimates, hertz.</param>
/// <param name="TrackingGraceMs">How long a holding hand may lose tracking and still hold, milliseconds; 0 lets go at once.</param>
public sealed record ManipulationSmoothing(
    float PositionMinCutoffHz = 1.0f,
    float PositionBeta = 10f,
    float RotationMinCutoffHz = 1.0f,
    float RotationBeta = 1.5f,
    float ScaleMinCutoffHz = 1.0f,
    float ScaleBeta = 3f,
    float DerivativeCutoffHz = 1.0f,
    long TrackingGraceMs = 150L);

/// <summary>
/// The One-Euro filter of <see cref="ManipulationSmoothing"/> on a <see cref="ManipulationTransform"/>: the same steps as
/// the Kotlin implementation, in <c>float</c>, so both give the same results.
/// </summary>
internal sealed class TransformFilter
{
    /// <summary>A gap between frames longer than this restarts the filter, milliseconds.</summary>
    private const long MaxGapMs = 250L;

    private bool primed;
    private long lastMs;
    private float px, py, pz, vx, vy, vz, qx, qy, qz, qw = 1f, angularSpeed, s = 1f, scaleSpeed;

    /// <summary>Starts again from <paramref name="t"/> at <paramref name="timeMs"/>.</summary>
    public void Reset(ManipulationTransform t, long timeMs)
    {
        Vec3 p = t.Pose.Position; Quat q = t.Pose.Rotation;
        px = p.X; py = p.Y; pz = p.Z;
        qx = q.X; qy = q.Y; qz = q.Z; qw = q.W;
        s = t.Scale;
        vx = 0f; vy = 0f; vz = 0f; angularSpeed = 0f; scaleSpeed = 0f;
        lastMs = timeMs;
        primed = true;
    }

    /// <summary>Forgets the state: the next <see cref="Filter"/> returns its input.</summary>
    public void Clear() => primed = false;

    /// <summary>The filtered transform for <paramref name="raw"/> at <paramref name="timeMs"/>.</summary>
    public ManipulationTransform Filter(ManipulationTransform raw, long timeMs, ManipulationSmoothing c)
    {
        long dtMs = timeMs - lastMs;
        if (!primed || dtMs > MaxGapMs) { Reset(raw, timeMs); return raw; }
        if (dtMs <= 0L) return Current();
        float dt = dtMs / 1000f;
        lastMs = timeMs;
        float ad = Alpha(dt, c.DerivativeCutoffHz);
        Vec3 p = raw.Pose.Position;
        vx += ad * ((p.X - px) / dt - vx); vy += ad * ((p.Y - py) / dt - vy); vz += ad * ((p.Z - pz) / dt - vz);
        float ap = Alpha(dt, c.PositionMinCutoffHz + c.PositionBeta * MathF.Sqrt(vx * vx + vy * vy + vz * vz));
        px += ap * (p.X - px); py += ap * (p.Y - py); pz += ap * (p.Z - pz);
        Quat q = raw.Pose.Rotation;
        float dot = qx * q.X + qy * q.Y + qz * q.Z + qw * q.W;
        float sign = dot < 0f ? -1f : 1f;
        dot = MathF.Min(MathF.Abs(dot), 1f);
        angularSpeed += ad * (2f * KMath.Acos(dot) / dt - angularSpeed);
        float ar = Alpha(dt, c.RotationMinCutoffHz + c.RotationBeta * angularSpeed);
        float nx = qx + (q.X * sign - qx) * ar, ny = qy + (q.Y * sign - qy) * ar;
        float nz = qz + (q.Z * sign - qz) * ar, nw = qw + (q.W * sign - qw) * ar;
        float n = MathF.Sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
        if (n > 1e-6f) { qx = nx / n; qy = ny / n; qz = nz / n; qw = nw / n; } else { qx = q.X; qy = q.Y; qz = q.Z; qw = q.W; }
        float rs = raw.Scale;
        scaleSpeed += ad * (MathF.Abs(rs - s) / (dt * MathF.Max(s, 1e-4f)) - scaleSpeed);
        float asc = Alpha(dt, c.ScaleMinCutoffHz + c.ScaleBeta * scaleSpeed);
        s += asc * (rs - s);
        return Current();
    }

    private ManipulationTransform Current() => new(new Pose3(new Vec3(px, py, pz), new Quat(qx, qy, qz, qw)), s);

    /// <summary>The blend factor of a first-order low-pass at <paramref name="cutoffHz"/> over <paramref name="dt"/> seconds.</summary>
    private static float Alpha(float dt, float cutoffHz)
    {
        if (cutoffHz <= 0f) return 0f;
        float tau = 1f / (2f * (float)Math.PI * cutoffHz);
        return 1f / (1f + tau / dt);
    }
}

/// <summary>What an <see cref="ObjectManipulator"/> is doing.</summary>
public enum ManipulationPhase
{
    /// <summary>Nothing holds the object.</summary>
    Idle,

    /// <summary>One hand holds it near (pinching at the object): it moves and turns with the hand.</summary>
    Near,

    /// <summary>One hand holds it with its ray: it slides along the ray and nearer or farther as the hand pulls or pushes.</summary>
    Far,

    /// <summary>Two hands hold it: it moves, turns and scales with them.</summary>
    TwoHanded,

    /// <summary>A hand drags one of the <see cref="BoundsControl"/>'s handles.</summary>
    Handle,
}

/// <summary>One frame of an <see cref="ObjectManipulator"/>.</summary>
/// <param name="Phase">What is happening.</param>
/// <param name="Transform">The object's transform after this frame.</param>
/// <param name="Bounds">The object's bounds after this frame.</param>
/// <param name="Grabbing">The hands holding the object (or a handle).</param>
/// <param name="Hovered">The hands near the object or pointing at it while not holding it.</param>
/// <param name="Rays">Each tracked hand's ray, for drawing.</param>
/// <param name="RayHits">Where each hand's ray meets the bounds (or the grabbed handle), for a cursor.</param>
/// <param name="Handle">The handle being dragged, or null.</param>
/// <param name="HoveredHandle">The handle a hand would grab now (near or with its ray), or null.</param>
/// <param name="Started">A grab began this frame (the phase left <see cref="ManipulationPhase.Idle"/>).</param>
/// <param name="Ended">The last hand let go this frame.</param>
public sealed record ManipulationState(
    ManipulationPhase Phase,
    ManipulationTransform Transform,
    OrientedBox Bounds,
    IReadOnlySet<HandSide> Grabbing,
    IReadOnlySet<HandSide> Hovered,
    IReadOnlyDictionary<HandSide, Ray3> Rays,
    IReadOnlyDictionary<HandSide, Vec3> RayHits,
    BoundsHandle? Handle = null,
    BoundsHandle? HoveredHandle = null,
    bool Started = false,
    bool Ended = false);

/// <summary>
/// Grab, move, turn and scale an object with the hands. Feed it every <see cref="HandsFrame"/> (<see cref="Update"/>);
/// it returns the object's new <see cref="ManipulationTransform"/> for the caller to apply.
/// <list type="bullet">
/// <item>A pinch that starts at the object (within <see cref="ObjectManipulatorConfig.NearGrabM"/> of its bounds)
/// holds it near: it moves and turns with the hand (<see cref="ManipulationMath.OneHandNear"/>).</item>
/// <item>A pinch that starts while the hand ray points at it holds it from afar (<see cref="ManipulationMath.OneHandFar"/>).
/// So does one that starts within <see cref="FarGrabGraceMs"/> of the ray last pointing at it, while the ray is still
/// within <see cref="FarGrabGraceDeg"/> of it: closing the fingers moves the ray, and the pinch grabs the object the ray
/// was on.</item>
/// <item>With both hands holding it, it moves, turns and scales between them (<see cref="ManipulationMath.TwoHands"/>).</item>
/// <item>When <see cref="Bounds"/> is set and visible, a pinch at one of its handles drags that handle instead.</item>
/// <item><see cref="TransformConstraints"/>, when set, limit every result after <see cref="ObjectManipulatorConfig.Constraints"/>.</item>
/// </list>
/// A pinch that starts away from the object never grabs it, even when the hand then moves onto it. Letting go of one of
/// two hands continues with the other from where the object is. Pure state on the frames' clock
/// (<see cref="HandsFrame.TimeMs"/>).
/// <para>Two settings are off by default and recommended on a device: <see cref="Smoothing"/> steadies the motion
/// against tracking jitter, and <see cref="RayPaddingDeg"/> makes the object easier to point at from a distance.</para>
/// </summary>
public sealed class ObjectManipulator
{
    private enum Mode { None, Near, Far, Handle }

    private sealed class Hand
    {
        public readonly HandSide Side;
        public readonly PinchRecognizer Pinch;
        public readonly HandRay RayFinder;
        public bool WasPinching;
        public bool JustPinched;
        public Mode Mode;
        public Pose3? Grip;
        public Ray3? Ray;
        public Ray3? LastRay;
        public Pose3 StartGrip = Pose3.Identity;
        public Ray3? StartRay;
        public float StartDistance;
        public float Distance;
        public long SeenMs;
        /// <summary>The last frame the ray was on the object, if <see cref="RayOnSeen"/>.</summary>
        public long RayOnMs;
        public bool RayOnSeen;

        public Hand(HandSide side, ObjectManipulatorConfig config)
        {
            Side = side;
            Pinch = new PinchRecognizer(config.Pinch);
            RayFinder = new HandRay(config.Ray);
        }
    }

    /// <summary>The sets of hands by flags (bit 0 left, bit 1 right): shared, so a frame needs no new set.</summary>
    private static readonly IReadOnlySet<HandSide>[] Sides =
    {
        new HashSet<HandSide>(), new HashSet<HandSide> { HandSide.Left }, new HashSet<HandSide> { HandSide.Right },
        new HashSet<HandSide> { HandSide.Left, HandSide.Right },
    };

    private static readonly IReadOnlyDictionary<HandSide, Ray3> NoRays = new ReadOnlyDictionary<HandSide, Ray3>(new Dictionary<HandSide, Ray3>());
    private static readonly IReadOnlyDictionary<HandSide, Vec3> NoHits = new ReadOnlyDictionary<HandSide, Vec3>(new Dictionary<HandSide, Vec3>());
    private static readonly IReadOnlyList<TransformConstraint> NoConstraints = Array.Empty<TransformConstraint>();

    private ManipulationTransform current;
    private IReadOnlyList<TransformConstraint> transformConstraints = NoConstraints;
    // An array, left then right: per-frame loops over it allocate nothing.
    private Hand[] hands;
    private ObjectManipulatorConfig handConfig;
    private ManipulationTransform start;
    private Pose3 head = new(new Vec3(0f, 1.6f, 0f));
    private bool wasActive;
    private readonly TransformFilter filter = new();
    private long lastMs;

    /// <summary>A manipulator for an object at <paramref name="transform"/> whose unscaled half size is <paramref name="halfExtents"/>.</summary>
    /// <param name="transform">The object's transform to start from (see <see cref="Transform"/>).</param>
    /// <param name="halfExtents">The object's unscaled half size along its local axes, metres (see <see cref="HalfExtents"/>).</param>
    /// <param name="config">The thresholds and constraints (the defaults when null).</param>
    public ObjectManipulator(ManipulationTransform transform, Vec3 halfExtents, ObjectManipulatorConfig? config = null)
    {
        current = transform;
        start = transform;
        HalfExtents = halfExtents;
        Config = config ?? new ObjectManipulatorConfig();
        handConfig = Config;
        hands = NewHands();
    }

    /// <summary>The thresholds and constraints; changing the pinch or ray tuning lets go of the object.</summary>
    public ObjectManipulatorConfig Config { get; set; }

    /// <summary>
    /// The object's transform. Set it to move the object from code; a grab in progress continues from there. A value
    /// set here is taken as it is: <see cref="TransformConstraints"/> do not change it (they restart from it during a
    /// grab).
    /// </summary>
    public ManipulationTransform Transform
    {
        get => current;
        set { current = value; filter.Reset(value, lastMs); Restart(); }
    }

    /// <summary>
    /// Smoothing of the object's motion while it is held, or null (the default) for none: the object then follows the
    /// hands exactly, frame by frame. On real hand tracking set it (<c>new ManipulationSmoothing()</c>), so a held object
    /// stays steady while the hands move slowly and still keeps up with quick moves. When the last hand lets go the object
    /// stays where it was drawn. Setting it during a grab takes effect from the next frame.
    /// </summary>
    public ManipulationSmoothing? Smoothing { get; set; }

    /// <summary>
    /// How far, in degrees seen from the ray's origin, a hand ray may pass beside the object's bounds and still hit it
    /// (for a far grab, hover and <see cref="ManipulationState.RayHits"/>). 0 (the default) hits the bounds only. 1.5 to
    /// 2 degrees makes a small, far object easy to point at. A miss within the padding hits the bounds at the point
    /// nearest to the ray, where a cursor is drawn. See <see cref="RayHit(Ray3)"/>.
    /// </summary>
    public float RayPaddingDeg { get; set; }

    /// <summary>
    /// How long after the hand ray was last on the object (with <see cref="RayPaddingDeg"/>) a pinch still grabs it from
    /// afar, milliseconds. Closing the fingers moves the hand, and with it the ray: on the frame the pinch is recognised
    /// the ray has often slipped a few degrees off a small, far object it was on while the fingers were open. Within this
    /// time (and <see cref="FarGrabGraceDeg"/>) the pinch grabs the object the ray was on, the one drawn as hovered. 0
    /// grabs only with the ray on the object on the pinch's first frame. 200 (the default) is a starting point to tune on
    /// a device. The grab starts from the ray as it is on that frame, so the object does not jump. See
    /// <see cref="FarGrabGrace"/>.
    /// </summary>
    public long FarGrabGraceMs { get; set; } = 200L;

    /// <summary>
    /// How far beyond <see cref="RayPaddingDeg"/>, in degrees seen from the ray's origin, the ray may have moved off the
    /// object and still grab it within <see cref="FarGrabGraceMs"/>. A flick of the ray to something else does not grab
    /// the object it left. 5 (the default) covers the ray's movement while the fingers close.
    /// </summary>
    public float FarGrabGraceDeg { get; set; } = 5f;

    /// <summary>The object's unscaled half size along its local axes, metres.</summary>
    public Vec3 HalfExtents { get; set; }

    /// <summary>Handles around the object (scale and rotate), or null for none. They can be grabbed while visible.</summary>
    public BoundsControl? Bounds { get; set; }

    /// <summary>
    /// Extra limits on every result of a grab (near, far, two-handed and handle drags), run in list order after
    /// <see cref="ObjectManipulatorConfig.Constraints"/>; a later entry overrides an earlier one. Each one's
    /// <see cref="TransformConstraint.Start"/> is called when a grab begins, whenever the set of holding hands changes,
    /// and when this list is replaced during a grab. Empty (the default) changes nothing. See
    /// <see cref="Manipulation.TransformConstraints"/>.
    /// </summary>
    public IReadOnlyList<TransformConstraint> TransformConstraints
    {
        get => transformConstraints;
        set
        {
            transformConstraints = value ?? NoConstraints;
            if (HoldingPhase() != ManipulationPhase.Idle) StartConstraints();
        }
    }

    /// <summary>The object's current bounds.</summary>
    public OrientedBox Box => OrientedBox.Of(current, HalfExtents);

    private Hand[] NewHands() => new[] { new Hand(HandSide.Left, Config), new Hand(HandSide.Right, Config) };

    /// <summary>Lets go of everything (for example when the object is removed or hidden).</summary>
    public void Release()
    {
        for (int i = 0; i < hands.Length; i++) hands[i].Mode = Mode.None;
        Bounds?.End();
        wasActive = false;
        filter.Clear();
    }

    /// <summary>
    /// The distance along <paramref name="ray"/> at which it hits the object's current bounds, with
    /// <see cref="RayPaddingDeg"/> of padding, or null when it misses. The same test decides far grabs and hover, so use
    /// it to compare the object with other targets along a ray (for example for an <c>InputArbiter</c>).
    /// </summary>
    public float? RayHit(Ray3 ray) => RayHit(Box, ray);

    /// <summary>
    /// When a pinch starting now with <paramref name="side"/>'s hand ray at <paramref name="ray"/> would grab the object
    /// from afar through <see cref="FarGrabGraceMs"/> alone, the object's distance along the ray (the projection of its
    /// centre, at least 0); else null. That is: <see cref="ObjectManipulatorConfig.FarGrab"/> is on, the ray misses the
    /// object (<see cref="RayHit(Ray3)"/> is null), but it was on it within <see cref="FarGrabGraceMs"/> before
    /// <paramref name="timeMs"/> (in the frames this manipulator has seen) and is within <see cref="FarGrabGraceDeg"/> of
    /// it. For an <c>InputArbiter</c>: use <c>RayHit(ray) ?? FarGrabGrace(side, ray, timeMs)</c> as the object's
    /// distance, so it keeps the hand while the ray slips off it and a panel in front of it still wins.
    /// </summary>
    public float? FarGrabGrace(HandSide side, Ray3 ray, long timeMs)
    {
        if (!Config.FarGrab) return null;
        OrientedBox box = Box;
        if (RayHit(box, ray) != null || !InGrace(hands[side == HandSide.Left ? 0 : 1], box, ray, timeMs)) return null;
        return MathF.Max((box.Pose.Position - ray.Origin).Dot(ray.Direction), 0f);
    }

    /// <summary>Whether <paramref name="h"/>'s ray was on the object within the grace and <paramref name="ray"/> is within the grace angle.</summary>
    private bool InGrace(Hand h, OrientedBox box, Ray3 ray, long timeMs)
    {
        long grace = FarGrabGraceMs;
        if (grace <= 0L || !h.RayOnSeen) return false;
        long since = timeMs - h.RayOnMs;
        return since >= 0L && since <= grace && RayHit(box, ray, MathF.Max(RayPaddingDeg, 0f) + MathF.Max(FarGrabGraceDeg, 0f)) != null;
    }

    private float? RayHit(OrientedBox box, Ray3 ray) => RayHit(box, ray, RayPaddingDeg);

    private float? RayHit(OrientedBox box, Ray3 ray, float pad)
    {
        if (box.Intersect(ray) is float t) return t;
        if (pad <= 0f) return null;
        Vec3 c = box.Pose.Position;
        float along = (c.X - ray.Origin.X) * ray.Direction.X + (c.Y - ray.Origin.Y) * ray.Direction.Y + (c.Z - ray.Origin.Z) * ray.Direction.Z;
        if (along <= 0f) return null;
        float r = along * KMath.Tan(KMath.Rad(pad));
        return new OrientedBox(box.Pose, new Vec3(box.HalfExtents.X + r, box.HalfExtents.Y + r, box.HalfExtents.Z + r)).Intersect(ray);
    }

    /// <summary>Advances with <paramref name="frame"/> (its time is <see cref="HandsFrame.TimeMs"/>) and returns the state after it.</summary>
    public ManipulationState Update(HandsFrame frame)
    {
        if (handConfig.Pinch != Config.Pinch || handConfig.Ray != Config.Ray)
        {
            Release();
            hands = NewHands();
            handConfig = Config;
        }
        if (frame.Head is Pose3 h0) head = h0;
        ManipulationConstraints c = Config.Constraints;
        ManipulationSmoothing? smooth = Smoothing;
        bool changed = false;
        // 1. Read each hand; let go on release or loss of tracking.
        for (int i = 0; i < hands.Length; i++)
        {
            Hand h = hands[i];
            HandFrame? hf = frame.Hand(h.Side);
            Pose3? grip = ManipulationMath.Grip(hf);
            // A holding hand lost for a moment keeps holding with its last grip and ray (smoothing's tracking grace).
            if (grip == null && h.Mode != Mode.None && smooth != null && frame.TimeMs - h.SeenMs <= smooth.TrackingGraceMs)
            {
                h.JustPinched = false;
                continue;
            }
            h.Ray = h.RayFinder.Update(hf, frame.Head, frame.TimeMs);
            if (h.Ray != null) h.LastRay = h.Ray;
            bool pinching = h.Pinch.Update(hf);
            h.JustPinched = pinching && !h.WasPinching;
            h.WasPinching = pinching;
            h.Grip = grip;
            if (grip != null) h.SeenMs = frame.TimeMs;
            if (h.Mode != Mode.None && (!pinching || h.Grip == null))
            {
                if (h.Mode == Mode.Handle) Bounds?.End();
                h.Mode = Mode.None;
                changed = true;
            }
        }
        // 2. New grabs: a pinch that starts at a handle, at the object, or with the ray on the object.
        OrientedBox box = Box;
        for (int i = 0; i < hands.Length; i++)
        {
            Hand h = hands[i];
            if (!h.JustPinched || h.Mode != Mode.None || h.Grip is not Pose3 grip) continue;
            if (AnyMode(Mode.Handle)) continue; // a handle drag is exclusive
            BoundsControl? b = Bounds != null && Bounds.Visible && !AnyHolding() ? Bounds : null;
            BoundsHandle? nearHandle = b?.HitTest(box, grip.Position, c);
            (BoundsHandle Handle, float DistanceM)? farHandle = nearHandle == null && h.Ray is Ray3 r0 ? b?.HitTest(box, r0, c) : null;
            if (nearHandle is BoundsHandle nh)
            {
                b!.Begin(nh, grip.Position, current);
                h.Mode = Mode.Handle;
                h.StartRay = null;
            }
            else if (farHandle is { } fh)
            {
                b!.Begin(fh.Handle, h.Ray!.Value.At(fh.DistanceM), current);
                h.Mode = Mode.Handle;
                h.StartRay = h.Ray;
                h.StartDistance = fh.DistanceM;
            }
            else if (box.DistanceTo(grip.Position) <= Config.NearGrabM) h.Mode = Mode.Near;
            // The ray on the object, or just off it after it was on it (the hover drawn on the frames before).
            else if (Config.FarGrab && h.Ray is Ray3 r1 && (RayHit(box, r1) != null || InGrace(h, box, r1, frame.TimeMs))) h.Mode = Mode.Far;
            if (h.Mode != Mode.None) changed = true;
        }
        // 3. Whenever the set of holding hands changes, continue from where the object is.
        if (changed) Restart();
        // 4. Move the object.
        int holding = 0;
        Hand? handle = null, single = null;
        for (int i = 0; i < hands.Length; i++)
        {
            if (hands[i].Mode == Mode.None) continue;
            holding++;
            single ??= hands[i];
            if (hands[i].Mode == Mode.Handle && handle == null) handle = hands[i];
        }
        ManipulationTransform before = current;
        if (handle != null)
        {
            Vec3? point = handle.StartRay != null ? (handle.Ray ?? handle.LastRay)?.At(handle.StartDistance) : handle.Grip?.Position;
            if (point is Vec3 p && Bounds != null) current = Bounds.Drag(p, c);
        }
        else if (holding >= 2)
        {
            Hand a = hands[0], b = hands[1];
            current = ManipulationMath.TwoHands(a.StartGrip.Position, b.StartGrip.Position, a.Grip!.Value.Position, b.Grip!.Value.Position, start, c);
        }
        else if (holding == 1)
        {
            Hand h = single!;
            if (h.Mode == Mode.Near) current = ManipulationMath.OneHandNear(h.StartGrip, h.Grip!.Value, start, c);
            else if (h.Ray is Ray3 r && h.StartRay is Ray3 sr) // otherwise the ray is hidden for a moment: hold still
            {
                h.Distance = ManipulationMath.FarDistance(h.StartDistance, head.Position, h.StartGrip.Position, h.Grip!.Value.Position,
                    Config.FarDistanceGain, Config.MinFarDistanceM);
                current = ManipulationMath.OneHandFar(sr, h.StartDistance, r, h.Distance, start, c);
            }
        }
        IReadOnlyList<TransformConstraint> constraints = transformConstraints;
        if (holding > 0 && constraints.Count > 0)
            current = ManipulationMath.ApplyConstraints(current, constraints, new ConstraintContext(head, HoldingPhase()));
        bool active = holding > 0;
        bool started = active && !wasActive;
        bool ended = !active && wasActive;
        wasActive = active;
        // 5. Smooth what is drawn; on release the object stays where it was drawn.
        if (smooth != null && active)
        {
            if (started) filter.Reset(before, frame.TimeMs);
            current = filter.Filter(current, frame.TimeMs, smooth);
        }
        else if (!active)
        {
            filter.Clear();
        }
        lastMs = frame.TimeMs;
        return State(started, ended);
    }

    private bool AnyMode(Mode mode)
    {
        for (int i = 0; i < hands.Length; i++) if (hands[i].Mode == mode) return true;
        return false;
    }

    private bool AnyHolding()
    {
        for (int i = 0; i < hands.Length; i++) if (hands[i].Mode != Mode.None) return true;
        return false;
    }

    /// <summary>Takes the current transform and the holding hands' current grips and rays as the new start.</summary>
    private void Restart()
    {
        start = current;
        OrientedBox box = Box;
        for (int i = 0; i < hands.Length; i++)
        {
            Hand h = hands[i];
            if (h.Mode == Mode.None || h.Mode == Mode.Handle) continue;
            h.StartGrip = h.Grip ?? h.StartGrip;
            if (h.Mode == Mode.Far)
            {
                Ray3? r = h.Ray ?? h.LastRay;
                h.StartRay = r;
                h.StartDistance = r is Ray3 ray ? box.Intersect(ray) ?? MathF.Max((current.Pose.Position - ray.Origin).Dot(ray.Direction), 0f) : 0f;
                h.Distance = h.StartDistance;
            }
        }
        if (transformConstraints.Count > 0 && HoldingPhase() != ManipulationPhase.Idle) StartConstraints();
    }

    /// <summary>Calls <see cref="TransformConstraint.Start"/> on each of <see cref="TransformConstraints"/> with the current transform.</summary>
    private void StartConstraints()
    {
        IReadOnlyList<TransformConstraint> constraints = transformConstraints;
        if (constraints.Count == 0) return;
        var context = new ConstraintContext(head, HoldingPhase());
        for (int i = 0; i < constraints.Count; i++) constraints[i].Start(current, context);
    }

    /// <summary>The phase the holding hands make.</summary>
    private ManipulationPhase HoldingPhase()
    {
        int count = 0;
        bool near = false;
        for (int i = 0; i < hands.Length; i++)
        {
            switch (hands[i].Mode)
            {
                case Mode.Handle: return ManipulationPhase.Handle;
                case Mode.Near: count++; near = true; break;
                case Mode.Far: count++; break;
            }
        }
        if (count == 0) return ManipulationPhase.Idle;
        if (count >= 2) return ManipulationPhase.TwoHanded;
        return near ? ManipulationPhase.Near : ManipulationPhase.Far;
    }

    private ManipulationState State(bool started, bool ended)
    {
        OrientedBox box = Box;
        ManipulationConstraints c = Config.Constraints;
        BoundsControl? b = Bounds != null && Bounds.Visible ? Bounds : null;
        // The sides as flags (bit 0 left, bit 1 right), turned into shared constant sets below; the maps only when needed.
        int grabbing = 0, hovered = 0;
        Dictionary<HandSide, Ray3>? rays = null;
        Dictionary<HandSide, Vec3>? hits = null;
        BoundsHandle? hoveredHandle = null;
        for (int i = 0; i < hands.Length; i++)
        {
            Hand h = hands[i];
            int bit = h.Side == HandSide.Left ? 1 : 2;
            Ray3? ray = h.Ray;
            if (ray is Ray3 rv) (rays ??= new Dictionary<HandSide, Ray3>(2))[h.Side] = rv;
            Vec3? hit = null;
            switch (h.Mode)
            {
                case Mode.Handle:
                    grabbing |= bit;
                    if (h.StartRay != null && ray is Ray3 hr) hit = hr.At(h.StartDistance);
                    break;
                case Mode.Far:
                    grabbing |= bit;
                    if (ray is Ray3 fr) hit = fr.At(h.Distance);
                    break;
                case Mode.Near:
                    grabbing |= bit;
                    break;
                default:
                {
                    Pose3? grip = h.Grip;
                    BoundsHandle? nearHandle = grip is Pose3 g ? b?.HitTest(box, g.Position, c) : null;
                    (BoundsHandle Handle, float DistanceM)? farHandle = nearHandle == null && ray is Ray3 r2 ? b?.HitTest(box, r2, c) : null;
                    hoveredHandle ??= nearHandle ?? farHandle?.Handle;
                    float? handleT = farHandle?.DistanceM;
                    float? t = ray is Ray3 r3 ? handleT ?? RayHit(box, r3) : null;
                    bool near = grip is Pose3 g2 && box.DistanceTo(g2.Position) <= Config.NearHoverM;
                    if (near || t != null || nearHandle != null) hovered |= bit;
                    // The hover a pinch soon after may still grab (FarGrabGraceMs).
                    if (t != null && handleT == null) { h.RayOnMs = lastMs; h.RayOnSeen = true; }
                    // A hit in the padding beside the bounds is drawn on the bounds, at the point nearest the ray.
                    if (t is float tv)
                    {
                        Vec3 at = ray!.Value.At(tv);
                        hit = handleT != null || RayPaddingDeg <= 0f ? at : box.ClosestPoint(at);
                    }
                    break;
                }
            }
            if (hit is Vec3 hv) (hits ??= new Dictionary<HandSide, Vec3>(2))[h.Side] = hv;
        }
        return new ManipulationState(HoldingPhase(), current, box, Sides[grabbing], Sides[hovered],
            rays ?? NoRays, hits ?? NoHits, b?.Active, hoveredHandle, started, ended);
    }
}
