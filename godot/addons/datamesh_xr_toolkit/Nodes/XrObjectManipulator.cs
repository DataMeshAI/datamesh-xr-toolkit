// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Solvers.Manipulation;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Grab, move, turn and scale a <see cref="Node3D"/> with the hands, using the core's <see cref="ObjectManipulator"/>:
/// a pinch that starts at the object holds it near, a pinch that starts while the hand ray points at it holds it from
/// afar, and two hands move, turn and scale it between them. Each frame it reads <see cref="XrHandSource.Shared"/>,
/// runs the core and writes the result to <see cref="Target"/>'s global transform. Add an <see cref="XrBoundsControl"/>
/// for scale and rotate handles and an <see cref="XrAppBar"/> for Adjust, Done and Remove buttons.
/// </summary>
/// <remarks>
/// <para>
/// The object's bounds are a box of <see cref="HalfExtents"/> (unscaled, along the target's local axes) centred on the
/// target's origin, so centre the target's meshes on its origin. The target's uniform scale is the manipulation's
/// scale; keep its parents unscaled. While nothing holds the object, a transform set by your code (or an animation)
/// is taken as the new start.
/// </para>
/// <para>
/// Other input wins over a new grab: a hand that holds a button down this frame (<see cref="XrHandClaims"/>), or whose
/// ray meets a button group, its <see cref="XrButtonGroup.Bounds"/>, a panel with <see cref="XrPanel.BlocksFarRay"/>, a
/// shown hand menu or another manipulated object before it meets this object, is hidden from the manipulator until
/// its pinch opens. A pinch within <see cref="NearGrabM"/> of the object is never blocked by a ray. A hand that holds
/// the object keeps it, and is claimed each frame so a <see cref="XrPinchStick"/> on it lets go; the object in turn
/// stops <see cref="XrFarPointer"/> rays.
/// </para>
/// <para>
/// This is the toolkit's grab model for any node (no physics body needed). Physics pickup, throwing and grab points
/// are left to Godot XR Tools (<c>function_pickup</c>).
/// </para>
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrObjectManipulator : Node3D, IXrArbitrated
{
    /// <summary>Emitted when a grab begins (the first hand takes hold of the object or one of its handles).</summary>
    [Signal] public delegate void GrabStartedEventHandler();

    /// <summary>Emitted when the last hand lets go (or the manipulator is disabled, hidden or removed mid-grab).</summary>
    [Signal] public delegate void GrabEndedEventHandler();

    /// <summary>The manipulators in the tree, for far pointers.</summary>
    internal static readonly List<XrObjectManipulator> All = new();

    // How far from the ray's hit an object stops a far pointer's ray, metres (the pointer tests last frame's ray).
    private const float BlockerHalfM = 0.05f;
    private static readonly IReadOnlyList<TransformConstraint> NoConstraints = Array.Empty<TransformConstraint>();
    private static readonly IReadOnlyList<PokeButton> NoButtons = Array.Empty<PokeButton>();
    private static readonly FarTarget NoBlocker = new(Pose3.Identity, NoButtons);

    private readonly PinchRecognizer?[] pinches = new PinchRecognizer?[2];
    private readonly HandRay?[] rays = new HandRay?[2];
    private readonly bool[] latched = new bool[2];
    private readonly PinchRecognizer?[] wholePinches = new PinchRecognizer?[2];
    private readonly List<FarTarget> farTargets = new();
    private readonly List<XrButtonGroup?> farOwners = new();
    private ObjectManipulator? core;
    private ObjectManipulatorConfig config = new();
    private IReadOnlyList<TransformConstraint> transformConstraints = NoConstraints;
    private Vector3 halfExtents = new(0.05f, 0.05f, 0.05f);
    private Transform3D written;
    private bool hasWritten, enabled = true;

    /// <summary>
    /// Creates the manipulator. It updates after far pointers and button groups (so it sees which hands they claimed
    /// this frame) and before sticks (so a grab claims its hand first).
    /// </summary>
    public XrObjectManipulator() => ProcessPriority = -5;

    /// <summary>The node to move, or null (the default) for this node's parent.</summary>
    [Export] public Node3D? Target { get; set; }

    /// <summary>Half the object's unscaled size along the target's local axes, metres: its bounds for grabs and handles.</summary>
    [Export]
    public Vector3 HalfExtents
    {
        get => halfExtents;
        set
        {
            halfExtents = value;
            if (core != null) core.HalfExtents = value.ToXr();
        }
    }

    /// <summary>Whether the object can be grabbed. Turning it off lets go of the object.</summary>
    [Export]
    public bool Enabled
    {
        get => enabled;
        set
        {
            enabled = value;
            if (!value) Stop();
        }
    }

    /// <summary>A pinch that starts within this distance of the bounds grabs the object near, metres.</summary>
    [Export] public float NearGrabM { get => config.NearGrabM; set => Config = config with { NearGrabM = value }; }

    /// <summary>A hand whose pinch point is within this distance of the bounds hovers the object, metres.</summary>
    [Export] public float NearHoverM { get => config.NearHoverM; set => Config = config with { NearHoverM = value }; }

    /// <summary>Whether a pinch while the hand ray points at the object grabs it from afar.</summary>
    [Export] public bool FarGrab { get => config.FarGrab; set => Config = config with { FarGrab = value }; }

    /// <summary>How far a far-grabbed object moves along the ray per metre the hand moves toward or away from the eye.</summary>
    [Export] public float FarDistanceGain { get => config.FarDistanceGain; set => Config = config with { FarDistanceGain = value }; }

    /// <summary>A far-grabbed object comes no nearer than this along the ray, metres.</summary>
    [Export] public float MinFarDistanceM { get => config.MinFarDistanceM; set => Config = config with { MinFarDistanceM = value }; }

    /// <summary>Whether grabs may move the object.</summary>
    [Export] public bool AllowMove { get => config.Constraints.AllowMove; set => Constraints = config.Constraints with { AllowMove = value }; }

    /// <summary>Whether grabs may turn the object.</summary>
    [Export] public bool AllowRotate { get => config.Constraints.AllowRotate; set => Constraints = config.Constraints with { AllowRotate = value }; }

    /// <summary>Whether two hands and the corner handles may scale the object.</summary>
    [Export] public bool AllowScale { get => config.Constraints.AllowScale; set => Constraints = config.Constraints with { AllowScale = value }; }

    /// <summary>Turn only about the vertical axis, so an upright object stays upright.</summary>
    [Export] public bool KeepUpright { get => config.Constraints.KeepUpright; set => Constraints = config.Constraints with { KeepUpright = value }; }

    /// <summary>The smallest uniform scale.</summary>
    [Export] public float MinScale { get => config.Constraints.MinScale; set => Constraints = config.Constraints with { MinScale = value }; }

    /// <summary>The largest uniform scale.</summary>
    [Export] public float MaxScale { get => config.Constraints.MaxScale; set => Constraints = config.Constraints with { MaxScale = value }; }

    /// <summary>
    /// All the tuning (the core's defaults; tune per device). The exported values above edit it. Changing the pinch or
    /// ray tuning lets go of the object.
    /// </summary>
    public ObjectManipulatorConfig Config
    {
        get => config;
        set
        {
            if (value.Pinch != config.Pinch || value.Ray != config.Ray)
            {
                Array.Clear(pinches);
                Array.Clear(rays);
                Array.Clear(latched);
                Array.Clear(wholePinches);
            }
            config = value;
            if (core != null) core.Config = value;
        }
    }

    private ManipulationConstraints Constraints { set => Config = config with { Constraints = value }; }

    /// <summary>
    /// Whether the held object's motion is smoothed (<see cref="Smoothing"/> with the core's defaults). Off by default;
    /// turn it on for real hand tracking, which jitters.
    /// </summary>
    [Export] public bool Smooth { get => smoothing != null; set => Smoothing = value ? smoothing ?? new ManipulationSmoothing() : null; }

    /// <summary>
    /// The smoothing of the held object's motion, or null for none (see <see cref="ObjectManipulator.Smoothing"/>).
    /// <see cref="Smooth"/> sets the defaults.
    /// </summary>
    public ManipulationSmoothing? Smoothing
    {
        get => smoothing;
        set { smoothing = value; if (core != null) core.Smoothing = value; }
    }

    private ManipulationSmoothing? smoothing;

    /// <summary>
    /// How far beside the object's bounds a hand ray may pass and still hit it, degrees (see
    /// <see cref="ObjectManipulator.RayPaddingDeg"/>). 0 by default; 1.5 to 2 makes a small, far object easy to point at.
    /// </summary>
    [Export]
    public float RayPaddingDeg
    {
        get => rayPaddingDeg;
        set { rayPaddingDeg = value; if (core != null) core.RayPaddingDeg = value; }
    }

    private float rayPaddingDeg;

    /// <summary>
    /// How long after the hand ray was last on the object a pinch still grabs it from afar, milliseconds (see
    /// <see cref="ObjectManipulator.FarGrabGraceMs"/>): closing the fingers moves the ray off a small, far object, and the
    /// pinch still grabs the object that was hovered. 200 by default; 0 turns it off.
    /// </summary>
    [Export]
    public long FarGrabGraceMs
    {
        get => farGrabGraceMs;
        set { farGrabGraceMs = value; if (core != null) core.FarGrabGraceMs = value; }
    }

    private long farGrabGraceMs = 200L;

    /// <summary>
    /// How far beyond <see cref="RayPaddingDeg"/> the ray may then be, degrees (see
    /// <see cref="ObjectManipulator.FarGrabGraceDeg"/>). 5 by default.
    /// </summary>
    [Export]
    public float FarGrabGraceDeg
    {
        get => farGrabGraceDeg;
        set { farGrabGraceDeg = value; if (core != null) core.FarGrabGraceDeg = value; }
    }

    private float farGrabGraceDeg = 5f;

    /// <summary>
    /// Extra limits on every grab's result, run in list order after the move, rotate and scale settings (see
    /// <see cref="Solvers.Manipulation.TransformConstraints"/>). Empty by default. Give each manipulator its own
    /// instances: the built-in constraints keep per-grab state.
    /// </summary>
    public IReadOnlyList<TransformConstraint> TransformConstraints
    {
        get => transformConstraints;
        set
        {
            transformConstraints = value ?? NoConstraints;
            if (core != null) core.TransformConstraints = transformConstraints;
        }
    }

    /// <summary>
    /// An app-level owner of the hands shared with other engines (other nodes with an <c>Arbiter</c>, or your own
    /// code), or null (the default: the manipulator sees every hand). When set, the manipulator takes its turn with the
    /// other nodes before any of them updates: it claims a hand that is near the object or whose ray meets it (from the
    /// whole frame), engaged while it holds the object or pinches as the owner, and releases it otherwise; a hand
    /// another owner has is treated as lost (and a pinch made meanwhile never grabs). See <see cref="InputArbiter"/>.
    /// </summary>
    public InputArbiter? Arbiter
    {
        get => arbiter;
        set
        {
            if (value == arbiter) return;
            ReleaseClaims();
            arbiter = value;
        }
    }

    private InputArbiter? arbiter;

    /// <summary>The priority of this manipulator's claims on <see cref="Arbiter"/> (higher wins; nearer wins at equal priority). Default 0.</summary>
    [Export] public int ArbiterPriority { get; set; }

    /// <summary>The core's state after the last update, or null before the first one and while disabled or hidden.</summary>
    public ManipulationState? State { get; private set; }

    /// <summary>Whether a hand holds the object (or one of its handles) now.</summary>
    public bool IsGrabbed => State is { Phase: not ManipulationPhase.Idle };

    /// <summary>The object's current bounds, world space, or null before the first update.</summary>
    public OrientedBox? Box => core?.Box;

    /// <summary>The handles drawn and grabbed with this object, or null (set by an <see cref="XrBoundsControl"/>).</summary>
    public XrBoundsControl? BoundsControl { get; private set; }

    /// <summary>The app bar placed under this object, or null (set by an <see cref="XrAppBar"/>).</summary>
    public XrAppBar? AppBar { get; private set; }

    /// <summary>Lets go of the object now (for example before removing it).</summary>
    public void Release() => Stop();

    /// <inheritdoc />
    public override void _EnterTree()
    {
        All.Add(this);
        XrArbitration.Join(this);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        Stop();
        All.Remove(this);
        XrArbitration.Leave(this, arbiter);
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        Node3D? target = Resolve();
        if (target == null || !enabled || !IsVisibleInTree() || !target.IsVisibleInTree())
        {
            Stop();
            return;
        }
        ObjectManipulator m = core ??= new ObjectManipulator(Read(target), halfExtents.ToXr(), config)
        {
            TransformConstraints = transformConstraints, Smoothing = smoothing, RayPaddingDeg = rayPaddingDeg,
            FarGrabGraceMs = farGrabGraceMs, FarGrabGraceDeg = farGrabGraceDeg,
        };
        // A transform set from outside (code, an animation) while idle is the new start.
        Transform3D now = target.GlobalTransform;
        if (!IsGrabbed && (!hasWritten || !Same(now, written))) m.Transform = Read(target);
        HandsFrame hands = XrHandSource.Shared;
        if (BoundsControl is { } b)
        {
            b.Control.Visible = b.IsVisibleInTree();
            m.Bounds = b.Control;
        }
        else
        {
            m.Bounds = null;
        }
        ManipulationState s = m.Update(Gate(hands, m));
        State = s;
        if (s.Phase != ManipulationPhase.Idle)
        {
            Write(target, s.Transform);
            if (s.Grabbing.Contains(HandSide.Left)) XrHandClaims.Claim(HandSide.Left);
            if (s.Grabbing.Contains(HandSide.Right)) XrHandClaims.Claim(HandSide.Right);
        }
        BoundsControl?.Draw(s, config.Constraints);
        AppBar?.Place(s.Bounds, Eye(hands));
        if (s.Started) EmitSignal(SignalName.GrabStarted);
        if (s.Ended) EmitSignal(SignalName.GrabEnded);
    }

    internal void Attach(XrBoundsControl bounds)
    {
        BoundsControl = bounds;
        if (AppBar != null) bounds.Visible = AppBar.Adjusting;
    }

    internal void Detach(XrBoundsControl bounds)
    {
        if (BoundsControl == bounds) BoundsControl = null;
    }

    internal void Attach(XrAppBar bar) => AppBar = bar;

    internal void Detach(XrAppBar bar)
    {
        if (AppBar == bar) AppBar = null;
    }

    /// <summary>
    /// For far pointers: a small face across <paramref name="ray"/> where it enters this object's bounds, so the
    /// object stops the ray. When the ray misses (or the object cannot be grabbed now) a target that nothing hits, so a
    /// far pointer's list keeps its length (a changed layout would cancel a press in progress).
    /// </summary>
    internal FarTarget FarBlocker(Ray3? ray)
    {
        if (ray is not Ray3 r || core == null || !enabled || !IsVisibleInTree()) return NoBlocker;
        if (core.Box.Intersect(r) is not float t || t <= 0f) return NoBlocker;
        var face = new Pose3(r.At(t), Quat.LookRotation(r.Direction));
        return new FarTarget(face, NoButtons, new RectM(-BlockerHalfM, -BlockerHalfM, BlockerHalfM, BlockerHalfM));
    }

    /// <summary>
    /// The frame the core sees: the hands that other input has this frame (or kept since their pinch began), or that
    /// another owner has on <see cref="Arbiter"/>, left out.
    /// </summary>
    private HandsFrame Gate(HandsFrame hands, ObjectManipulator m)
    {
        HandsFrame owned = XrArbitration.FrameFor(this, hands);
        HandFrame? left = hands.Left, right = hands.Right;
        bool dropped = false;
        for (int i = 0; i < 2; i++)
        {
            var side = (HandSide)i;
            HandFrame? hand = hands.Hand(side);
            bool pinching = (pinches[i] ??= new PinchRecognizer(config.Pinch)).Update(hand);
            Ray3? ray = (rays[i] ??= new HandRay(config.Ray)).Update(hand, hands.Head, hands.TimeMs);
            bool lost = hand != null && owned.Hand(side) == null;
            bool holding = !lost && State != null && State.Grabbing.Contains(side), blocked = lost;
            if (holding)
            {
                latched[i] = false;
            }
            else
            {
                if (latched[i] && !pinching) latched[i] = false;
                blocked = blocked || latched[i] || XrHandClaims.IsClaimed(side) || RayBlocked(hand, ray, m, side, hands.TimeMs);
                // A pinch that began on something else (or while another owner had the hand) stays away from the
                // object until it opens.
                if (blocked && pinching) latched[i] = true;
            }
            if (!blocked) continue;
            if (side == HandSide.Left) left = null;
            else right = null;
            dropped = true;
        }
        return dropped ? new HandsFrame(left, right, hands.Head, hands.TimeMs) : hands;
    }

    void IXrArbitrated.ArbiterTurn(InputArbiter a, HandsFrame hands)
    {
        for (int i = 0; i < 2; i++)
        {
            var side = (HandSide)i;
            HandFrame? hand = hands.Hand(side);
            bool pinching = (wholePinches[i] ??= new PinchRecognizer(config.Pinch)).Update(hand);
            if (core == null || !enabled || !IsVisibleInTree())
            {
                a.Release(side, this);
                continue;
            }
            bool holding = State != null && State.Grabbing.Contains(side);
            bool engaged = holding || (pinching && !latched[i] && Equals(a.Owner(side), this));
            float? distance = null;
            OrientedBox box = core.Box;
            if (holding || !latched[i])
            {
                if (ManipulationMath.PinchPoint(hand) is Vec3 pinch && box.DistanceTo(pinch) is float near && near <= config.NearHoverM) distance = near;
                // On the object, or just off it while the fingers close (its far-grab grace), so the pinch still grabs it.
                else if (HandRay.Compute(hand, hands.Head, config.Ray) is Ray3 r && (core.RayHit(r) ?? core.FarGrabGrace(side, r, hands.TimeMs)) is float t) distance = t;
            }
            if (distance != null || engaged) a.Claim(side, this, ArbiterPriority, distance ?? 0f, engaged);
            else a.Release(side, this);
        }
    }

    /// <summary>Whether the hand's ray meets another far target before this object (near the object, never).</summary>
    private bool RayBlocked(HandFrame? hand, Ray3? ray, ObjectManipulator m, HandSide side, long timeMs)
    {
        if (ray is not Ray3 r) return false;
        OrientedBox box = m.Box;
        if (ManipulationMath.PinchPoint(hand) is Vec3 pinch && box.DistanceTo(pinch) <= config.NearGrabM) return false;
        // During the far-grab grace the object is where its centre is along the ray: a far target in front blocks it.
        float? reach = m.RayHit(r) ?? m.FarGrabGrace(side, r, timeMs);
        if (m.Bounds is { Visible: true } b && b.HitTest(box, r, config.Constraints) is { } handle)
            reach = reach is float t ? Math.Min(t, handle.DistanceM) : handle.DistanceM;
        if (reach is not float objectAt) return false;
        XrFarPointer.CollectTargets(farTargets, farOwners, r, this);
        return FarPointer.HitTest(r, farTargets, objectAt) != null;
    }

    private void Stop()
    {
        latched[0] = latched[1] = false;
        ReleaseClaims();
        if (core == null) return;
        bool was = IsGrabbed;
        core.Release();
        State = null;
        if (was) EmitSignal(SignalName.GrabEnded);
    }

    private void ReleaseClaims()
    {
        arbiter?.Release(HandSide.Left, this);
        arbiter?.Release(HandSide.Right, this);
    }

    private Node3D? Resolve() => Target ?? GetParent() as Node3D;

    private static Vec3 Eye(HandsFrame hands) => hands.Head?.Position ?? new Vec3(0f, 1.6f, 0f);

    private static ManipulationTransform Read(Node3D target)
    {
        Transform3D t = target.GlobalTransform;
        Vector3 s = t.Basis.Scale;
        return new ManipulationTransform(t.ToXr(), (s.X + s.Y + s.Z) / 3f);
    }

    private void Write(Node3D target, ManipulationTransform t)
    {
        var basis = new Basis(t.Pose.Rotation.ToGodot()).Scaled(new Vector3(t.Scale, t.Scale, t.Scale));
        target.GlobalTransform = new Transform3D(basis, t.Pose.Position.ToGodot());
        written = target.GlobalTransform;
        hasWritten = true;
    }

    private static bool Same(Transform3D a, Transform3D b) =>
        a.Origin.DistanceSquaredTo(b.Origin) < 1e-10f && a.Basis.X.DistanceSquaredTo(b.Basis.X) < 1e-10f
        && a.Basis.Y.DistanceSquaredTo(b.Basis.Y) < 1e-10f && a.Basis.Z.DistanceSquaredTo(b.Basis.Z) < 1e-10f;
}
