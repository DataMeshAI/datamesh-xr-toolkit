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
/// <item>A pinch that starts while the hand ray points at it holds it from afar (<see cref="ManipulationMath.OneHandFar"/>).</item>
/// <item>With both hands holding it, it moves, turns and scales between them (<see cref="ManipulationMath.TwoHands"/>).</item>
/// <item>When <see cref="Bounds"/> is set and visible, a pinch at one of its handles drags that handle instead.</item>
/// <item><see cref="TransformConstraints"/>, when set, limit every result after <see cref="ObjectManipulatorConfig.Constraints"/>.</item>
/// </list>
/// A pinch that starts away from the object never grabs it, even when the hand then moves onto it. Letting go of one of
/// two hands continues with the other from where the object is. Pure state on the frames' clock
/// (<see cref="HandsFrame.TimeMs"/>).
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
        set { current = value; Restart(); }
    }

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
        bool changed = false;
        // 1. Read each hand; let go on release or loss of tracking.
        for (int i = 0; i < hands.Length; i++)
        {
            Hand h = hands[i];
            HandFrame? hf = frame.Hand(h.Side);
            h.Ray = h.RayFinder.Update(hf, frame.Head, frame.TimeMs);
            if (h.Ray != null) h.LastRay = h.Ray;
            bool pinching = h.Pinch.Update(hf);
            h.JustPinched = pinching && !h.WasPinching;
            h.WasPinching = pinching;
            h.Grip = ManipulationMath.Grip(hf);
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
            else if (Config.FarGrab && h.Ray is Ray3 r1 && box.Intersect(r1) != null) h.Mode = Mode.Far;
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
                    float? t = ray is Ray3 r3 ? farHandle?.DistanceM ?? box.Intersect(r3) : null;
                    bool near = grip is Pose3 g2 && box.DistanceTo(g2.Position) <= Config.NearHoverM;
                    if (near || t != null || nearHandle != null) hovered |= bit;
                    if (t is float tv) hit = ray!.Value.At(tv);
                    break;
                }
            }
            if (hit is Vec3 hv) (hits ??= new Dictionary<HandSide, Vec3>(2))[h.Side] = hv;
        }
        return new ManipulationState(HoldingPhase(), current, box, Sides[grabbing], Sides[hovered],
            rays ?? NoRays, hits ?? NoHits, b?.Active, hoveredHandle, started, ended);
    }
}
