// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A virtual joystick for one hand: pinch anywhere to place it, drag to deflect it, open the fingers to let go
/// (<see cref="PinchDragStick"/>). <see cref="Axes"/> is -1..1 per axis in the stick's frame: by default the camera's
/// heading when the pinch started (x right, y up, z back toward the user), so "drag right" means right as the user sees
/// it. Short tracking losses (up to <c>LostGraceMs</c>) keep the stick; a pinch that presses a button never starts one
/// (<see cref="XrHandClaims"/>). Draws a dot at the pinch point, a ring of full travel and a pole from the centre. With
/// an <see cref="Arbiter"/>, a placed stick holds its hand against other engines until it ends.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrPinchStick : Node3D, IXrArbitrated
{
    /// <summary>Emitted when a stick starts (pinch placed).</summary>
    [Signal] public delegate void StartedEventHandler();

    /// <summary>Emitted when the stick ends (pinch opened, hand lost past the grace, or released).</summary>
    [Signal] public delegate void EndedEventHandler();

    private PinchDragStickConfig config = new();
    private PinchDragStick stick = new();
    private TrackingGrace grace = new();
    private Pose3 frame = Pose3.Identity;
    private Vector3 lastPoint;
    private MeshInstance3D? dot, ring, pole;
    private StandardMaterial3D? material;
    private InputArbiter? arbiter;

    /// <summary>Creates the stick; it updates after buttons, so a hand pressing a button is already claimed.</summary>
    public XrPinchStick() => ProcessPriority = 10;

    /// <summary>The hand that drives this stick.</summary>
    [Export] public HandSide Side { get; set; } = HandSide.Right;

    /// <summary>
    /// Use the camera's heading at pinch start as the axes' frame (default). Off: this node's global orientation.
    /// </summary>
    [Export] public bool FollowCamera { get; set; } = true;

    /// <summary>Draw the ring upright, facing the user (for up/down and left/right sticks); off: flat, for ground-plane sticks.</summary>
    [Export] public bool RingUpright { get; set; }

    /// <summary>Show the dot, ring and pole.</summary>
    [Export] public bool ShowVisuals { get; set; } = true;

    /// <summary>Full deflection distance, metres.</summary>
    [Export] public float TravelM { get => config.TravelM; set => Config = config with { TravelM = value }; }

    /// <summary>Dead zone, metres.</summary>
    [Export] public float DeadZoneM { get => config.DeadZoneM; set => Config = config with { DeadZoneM = value }; }

    /// <summary>The x dead zone grows by this times |y| (0 = axes independent).</summary>
    [Export] public float CrossConeX { get => config.CrossConeX; set => Config = config with { CrossConeX = value }; }

    /// <summary>The y dead zone grows by this times |x| (0 = axes independent).</summary>
    [Export] public float CrossConeY { get => config.CrossConeY; set => Config = config with { CrossConeY = value }; }

    /// <summary>Base smoothing cut-off, Hz.</summary>
    [Export] public float SmoothingHz { get => config.SmoothingHz; set => Config = config with { SmoothingHz = value }; }

    /// <summary>How long a lost hand keeps the stick, milliseconds.</summary>
    [Export] public long LostGraceMs { get => config.LostGraceMs; set => Config = config with { LostGraceMs = value }; }

    /// <summary>
    /// Let the centre follow a hand that moves past full deflection, so moving back eases the stick at once
    /// (<see cref="PinchDragStick.FollowHand"/>). Off (default): the centre stays where the pinch started.
    /// </summary>
    [Export] public bool FollowHand { get => stick.FollowHand; set => stick.FollowHand = value; }

    /// <summary>The full configuration (the core's defaults; tune per device). Setting it restarts the stick.</summary>
    public PinchDragStickConfig Config
    {
        get => config;
        set
        {
            config = value;
            stick = new PinchDragStick(value) { FollowHand = stick.FollowHand };
            grace = new TrackingGrace(value.LostGraceMs);
        }
    }

    /// <summary>
    /// An app-level owner of the hands shared with other engines, or null (the default) for the behaviour without one.
    /// When set, a placed stick claims its hand engaged (distance 0) until it ends, and a hand another owner has is
    /// treated as lost, so a pinch that another engine owns never places a stick. An idle stick claims nothing. See
    /// <see cref="InputArbiter"/>.
    /// </summary>
    public InputArbiter? Arbiter
    {
        get => arbiter;
        set
        {
            if (value == arbiter) return;
            arbiter?.Release(Side, this);
            arbiter = value;
        }
    }

    /// <summary>The priority of this stick's claims on <see cref="Arbiter"/> (higher wins). Default -10.</summary>
    [Export] public int ArbiterPriority { get; set; } = -10;

    /// <summary>The last state from the core.</summary>
    public StickState State { get; private set; } = StickState.Inactive;

    /// <summary>The deflection, -1..1 per axis in the stick's frame; zero when inactive or the hand is lost.</summary>
    public Vector3 Axes => State.Axes.ToGodot();

    /// <summary>Whether a stick is placed.</summary>
    public bool Active => State.Active;

    /// <summary>Whether the hand counts as tracked (short losses bridged by the grace).</summary>
    public bool Tracked { get; private set; }

    /// <summary>
    /// Whether the hand was tracked on the latest update, with no grace: false on every frame the hand is lost, also
    /// while the stick stays placed (for shaping <see cref="StickState.Offset"/> yourself, as <c>XrFlightSticks</c> does).
    /// </summary>
    public bool TrackedNow { get; private set; }

    /// <summary>
    /// The frame the stick measures its axes in (tracking space): while a stick is placed, the one taken when it started
    /// (see <see cref="FollowCamera"/>).
    /// </summary>
    public Pose3 Frame => frame;

    /// <summary>Ends the stick now (for example when the app pauses); a new one needs a fresh pinch.</summary>
    public void Release()
    {
        bool was = State.Active;
        stick.Release();
        State = StickState.Inactive;
        if (was) EmitSignal(SignalName.Ended);
    }

    /// <inheritdoc />
    public override void _EnterTree() => XrArbitration.Join(this);

    /// <inheritdoc />
    public override void _ExitTree() => XrArbitration.Leave(this, arbiter);

    void IXrArbitrated.ArbiterTurn(InputArbiter a, HandsFrame hands)
    {
        if (State.Active) a.Claim(Side, this, ArbiterPriority, 0f, engaged: true);
        else a.Release(Side, this);
    }

    /// <inheritdoc />
    public override void _Ready()
    {
        material = new StandardMaterial3D
        {
            ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded, NoDepthTest = true, RenderPriority = 1,
            Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
        };
        MeshInstance3D Add(string name, Mesh mesh)
        {
            var node = new MeshInstance3D { Name = name, Mesh = mesh, MaterialOverride = material, Visible = false, TopLevel = true };
            AddChild(node);
            // The node keeps the mesh: drop the wrapper now.
            mesh.Dispose();
            return node;
        }
        dot = Add("Dot", new SphereMesh { Radius = 0.006f, Height = 0.012f, RadialSegments = 12, Rings = 6 });
        ring = Add("Ring", new TorusMesh { InnerRadius = 0.9985f, OuterRadius = 1.0015f, Rings = 40, RingSegments = 6 });
        pole = Add("Pole", new CylinderMesh { TopRadius = 0.0015f, BottomRadius = 0.0015f, Height = 1, RadialSegments = 6 });
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        HandsFrame hands = XrArbitration.FrameFor(this, XrHandSource.Shared);
        HandFrame? hand = hands.Hand(Side);
        bool wasActive = State.Active;
        // Place the frame before the update that may start the stick: the core reads it on every update.
        if (!wasActive) frame = CurrentFrame();
        StickState s = stick.Update(hand, hands.TimeMs, frame);
        if (XrHandClaims.IsClaimed(Side))
        {
            stick.Release();
            s = StickState.Inactive;
        }
        State = s;
        TrackedNow = HandFrame.IsTracked(hand);
        Tracked = grace.Update(TrackedNow, hands.TimeMs);
        if (!wasActive && s.Active) EmitSignal(SignalName.Started);
        if (wasActive && !s.Active) EmitSignal(SignalName.Ended);
        Draw(hand);
    }

    private Pose3 CurrentFrame()
    {
        if (!FollowCamera || GetViewport()?.GetCamera3D() is not Camera3D camera) return GlobalTransform.ToXr();
        Vector3 forward = -camera.GlobalBasis.Z;
        forward.Y = 0;
        if (forward.LengthSquared() < 1e-6f) return Pose3.Identity;
        // Heading only: axes stay level when the user looks down at their hands.
        return new Pose3(Vec3.Zero, Basis.LookingAt(forward.Normalized(), Vector3.Up).GetRotationQuaternion().ToXr());
    }

    private void Draw(HandFrame? hand)
    {
        if (dot == null || ring == null || pole == null || material == null) return;
        material.AlbedoColor = XrStyle.Theme.Colors.Accent.ToGodot();
        if (HandFrame.PinchPoint(hand) is Vec3 p) lastPoint = p.ToGodot();
        dot.Visible = ShowVisuals && Tracked;
        bool stickShown = ShowVisuals && State.Active && State.Anchor != null;
        ring.Visible = pole.Visible = stickShown;
        if (dot.Visible)
        {
            // The dot grows as the fingers close.
            float gap = PinchRecognizer.Distance(hand) ?? 0.06f;
            float scale = State.Active || gap < config.Pinch.PinchM ? 1.3f : Mathf.Lerp(0.9f, 0.4f, Mathf.Clamp((gap - config.Pinch.PinchM) / 0.05f, 0, 1));
            dot.GlobalTransform = new Transform3D(Basis.Identity.Scaled(Vector3.One * scale), lastPoint);
        }
        if (!stickShown) return;
        Vector3 anchor = (State.Anchor!.Value + stick.Center).ToGodot();
        var rotation = new Basis(frame.Rotation.ToGodot());
        Basis ringBasis = RingUpright ? rotation * new Basis(Vector3.Right, Mathf.Pi / 2) : rotation;
        ring.GlobalTransform = new Transform3D(ringBasis.Scaled(Vector3.One * config.TravelM), anchor);
        Vector3 d = lastPoint - anchor;
        float length = d.Length();
        pole.Visible = length > 0.002f;
        if (!pole.Visible) return;
        Vector3 up = d / length, side = Mathf.Abs(up.Y) < 0.9f ? up.Cross(Vector3.Up).Normalized() : up.Cross(Vector3.Right).Normalized();
        pole.GlobalTransform = new Transform3D(new Basis(side, up * length, side.Cross(up)), anchor + d / 2);
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of what this node made in code while the engine is up (see XrPanel's _Notification).
        if (what == NotificationPredelete) material?.Dispose();
    }
}
