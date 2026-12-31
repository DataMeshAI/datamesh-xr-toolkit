// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Arcade;

/// <summary>
/// Target toss: take a ball out of the bag, throw it into one of three rings on the floor. The near ring scores 1, the
/// others 2 and 3; gold balls score double. The left palm turned up (or the left controller's Y button) opens the
/// radial menu; the HUD is a UI description shown by the toolkit's <see cref="XrUiHost"/> under the
/// <c>MixedRealityGame@1</c> rule profile (<see cref="Immersive"/>: <c>ImmersiveVR@1</c>). Grabbing and throwing are Godot
/// XR Tools' <c>function_pickup</c>, for controllers as they are and for bare hands through <see cref="HandGripTracker"/>.
/// Without an OpenXR runtime the game starts simulated hands (keyboard: see the add-on's XrHandSim).
/// </summary>
public partial class Arcade : Node3D
{
    /// <summary>Where the HUD's UI description is.</summary>
    public const string HudPath = "res://game/views/hud.json";

    /// <summary>The ball scene: a Godot XR Tools pickable.</summary>
    public const string BallScene = "res://game/ball.tscn";

    /// <summary>The head height of the simulated player, metres.</summary>
    public const float SimHeadHeightM = 1.6f;

    /// <summary>How far the simulated player looks down, degrees: the bag, the hands and the near ring in view.</summary>
    public const float SimHeadPitchDeg = 30f;

    /// <summary>The simulated head: at <see cref="SimHeadHeightM"/>, looking ahead and down by <see cref="SimHeadPitchDeg"/>.</summary>
    public static Transform3D SimHead =>
        new(new Basis(Vector3.Right, Mathf.DegToRad(-SimHeadPitchDeg)), new Vector3(0, SimHeadHeightM, 0));

    /// <summary>The rings: centre on the floor, radius and points.</summary>
    public static readonly (Vector3 Centre, float RadiusM, int Points)[] RingLayout =
    {
        (new Vector3(0, 0, -1.5f), 0.4f, 1),
        (new Vector3(0.5f, 0, -2.5f), 0.35f, 2),
        (new Vector3(-0.4f, 0, -3.4f), 0.3f, 3),
    };

    private readonly MutableXrUiData hudData = new();
    private readonly PalmUpRecognizer palmUp = new() { Sides = new HashSet<HandSide> { HandSide.Left } };
    private readonly List<RigidBody3D> balls = new();
    private readonly List<(XRController3D Controller, Node3D Pickup, bool IsHand, HandGripTracker? Grip)> grabbers = new();
    private bool palmWasUp, menuButtonWasDown, triggerWasDown;
    private readonly MeshInstance3D[] handMarkers = new MeshInstance3D[2];
    private Vector2 lastStick;

    /// <summary>Use <c>ImmersiveVR@1</c> and an opaque sky instead of <c>MixedRealityGame@1</c> and passthrough.</summary>
    [Export] public bool Immersive { get; set; }

    /// <summary>The rules: score, round, the bag.</summary>
    public ArcadeRules Rules { get; } = new();

    /// <summary>The actions the radial menu and the HUD run.</summary>
    public XrActionRegistry Actions { get; } = new();

    /// <summary>The rule profile in use.</summary>
    public RuleProfile Profile => Immersive ? RuleProfiles.ImmersiveVR : RuleProfiles.MixedRealityGame;

    /// <summary>The layout limits (the profile with the device, when an OpenXR runtime runs), or null when incompatible.</summary>
    public LayoutLimits? Limits { get; private set; }

    /// <summary>The simulated hands, or null on a device.</summary>
    public XrHandSim? Sim { get; private set; }

    /// <summary>The radial menu.</summary>
    public RadialMenu Menu { get; private set; } = null!;

    /// <summary>The inventory.</summary>
    public Bag Bag { get; private set; } = null!;

    /// <summary>Haptics and hand cues.</summary>
    public Feedback Feedback { get; private set; } = null!;

    /// <summary>The HUD.</summary>
    public XrUiHost Hud { get; private set; } = null!;

    /// <summary>Completes when the HUD was submitted: whether it is shown.</summary>
    public Task<bool> HudShown { get; private set; } = Task.FromResult(false);

    /// <summary>The bare-hand grips (left, right).</summary>
    public (HandGripTracker Left, HandGripTracker Right) Grips { get; private set; }

    /// <summary>The balls out of the bag.</summary>
    public IReadOnlyList<RigidBody3D> Balls => balls;

    /// <summary>The pickup (an XR Tools <c>function_pickup</c>) of a hand or controller node.</summary>
    public Node3D PickupOf(XRController3D controller) => grabbers.Find(g => g.Controller == controller).Pickup;

    /// <summary>The XR Tools pickups, with their controller nodes.</summary>
    public IReadOnlyList<(XRController3D Controller, Node3D Pickup, bool IsHand, HandGripTracker? Grip)> Grabbers => grabbers;

    /// <summary>Raised when a ball lands: its kind, the ring (1 to 3, or 0 for none) and the points.</summary>
    public event Action<BallKind, int, int>? Landed;

    /// <inheritdoc />
    public override void _Ready()
    {
        bool xr = StartXr();
        BuildWorld(xr);
        if (!xr)
        {
            Sim = new XrHandSim { Name = "SimulatedHands" };
            AddChild(Sim);
            Sim.HeadTransform = SimHead;
            Sim.SetHand(true, new Vector3(-0.2f, 1.25f, -0.3f), XrHandSim.HandPose.Open);
            Sim.SetHand(false, new Vector3(0.2f, 1.25f, -0.3f), XrHandSim.HandPose.Open);
        }
        BuildPlayer(xr);
        RegisterActions();

        LimitsResult limits = LayoutLimits.Of(Profile, xr ? XrDeviceProfiles.Current : null);
        Limits = limits is LimitsResult.Ok ok ? ok.Limits : null;
        if (Limits == null) GD.PushWarning($"arcade: {Profile.Name} does not fit this device: {limits}");

        Menu = new RadialMenu { Name = "RadialMenu" };
        AddChild(Menu);
        Menu.Setup(Actions, Limits, new[]
        {
            new RadialEntry("round.new", "New round"),
            new RadialEntry("bag.toggle", "Bag"),
            new RadialEntry("balls.recall", "Recall"),
            new RadialEntry("sound.toggle", "Sound"),
        });

        Bag = new Bag { Name = "Bag" };
        AddChild(Bag);
        Bag.Setup(Rules, new[] { Grips.Left, Grips.Right });
        Bag.GlobalTransform = new Transform3D(Basis.Identity, new Vector3(-0.2f, 1.15f, -0.38f))
            .LookingAt(new Vector3(-0.2f, 1.15f, -0.38f) - new Vector3(0.25f, 0.45f, 0.38f).Normalized(), Vector3.Up);
        Bag.ItemOut += SpawnBall;

        Hud = new XrUiHost { Name = "Hud" };
        AddChild(Hud);
        Rules.Changed += UpdateHud;
        UpdateHud();
        // The HUD is placed from the head once, when it is shown: wait for the head tracker's first pose.
        if (Limits != null)
        {
            Hud.Configure(Actions, hudData, Limits, audit: false);
            hudPending = new TaskCompletionSource<bool>();
            HudShown = hudPending.Task;
        }
    }

    private TaskCompletionSource<bool>? hudPending;

    private async void SubmitHud(TaskCompletionSource<bool> done) => done.SetResult(await Hud.Submit(FileAccess.GetFileAsString(HudPath)));

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        long now = XrHandSource.Clock();
        if (hudPending != null && XrHandSource.Shared.Head != null)
        {
            SubmitHud(hudPending);
            hudPending = null;
        }
        // Bare hands: the left palm up opens the menu there.
        PalmUpState palm = palmUp.Update(XrHandSource.Shared);
        if (palm.Shown && !palmWasUp && !Menu.IsOpen && palm.Palm is { } p)
            Menu.Open(p.Position.ToGodot() + new Vector3(0.12f, 0.06f, 0), HeadPosition());
        palmWasUp = palm.Shown;

        foreach (var g in grabbers)
        {
            // A controller's pickup rests while the same hand is tracked bare, so one hand never grabs twice.
            if (!g.IsHand) g.Pickup.Set("enabled", !(g.Controller.Tracker == "left_hand" ? Grips.Left.Tracked : Grips.Right.Tracked));
            if (g.IsHand || !g.Controller.GetIsActive()) continue;
            if (g.Controller.Tracker == "left_hand")
            {
                bool menuDown = g.Controller.IsButtonPressed("by_button");
                if (menuDown && !menuButtonWasDown)
                {
                    if (Menu.IsOpen) Menu.Close();
                    else Menu.Open(g.Controller.GlobalPosition + new Vector3(0, 0.1f, -0.05f), HeadPosition());
                }
                menuButtonWasDown = menuDown;
            }
            else
            {
                Vector2 stick = g.Controller.GetVector2("primary");
                bool trigger = g.Controller.GetFloat("trigger") > 0.6f;
                if (Menu.IsOpen)
                {
                    Menu.Point(stick);
                    Menu.Trigger(trigger, now);
                }
                else
                {
                    if (stick.Length() > 0.7f && lastStick.Length() <= 0.7f)
                        Bag.MoveFocus(Mathf.RoundToInt(stick.X), -Mathf.RoundToInt(stick.Y));
                    BagTrigger(trigger);
                }
                lastStick = stick;
            }
        }
        for (int i = 0; i < 2; i++)
        {
            HandGripTracker grip = i == 0 ? Grips.Left : Grips.Right;
            handMarkers[i].Visible = grip.PinchPoint != null;
            if (grip.PinchPoint is { } at) handMarkers[i].GlobalPosition = at;
            handMarkers[i].Scale = grip.Pinching ? new Vector3(0.6f, 0.6f, 0.6f) : Vector3.One;
        }
        CheckLandings();
    }

    /// <summary>A controller's trigger on the bag: each pull takes one ball out of the focused slot, however long it is held.</summary>
    public void BagTrigger(bool down)
    {
        if (down && !triggerWasDown) Bag.TakeFocused();
        triggerWasDown = down;
    }

    /// <summary>The ring (1 to 3) a point on the floor is in, or 0.</summary>
    public static int RingAt(Vector3 floorPoint)
    {
        foreach (var r in RingLayout)
        {
            Vector2 d = new(floorPoint.X - r.Centre.X, floorPoint.Z - r.Centre.Z);
            if (d.Length() <= r.RadiusM) return r.Points;
        }
        return 0;
    }

    private Vector3 HeadPosition() =>
        XrHandSource.Shared.Head is { } h ? h.Position.ToGodot() : new Vector3(0, SimHeadHeightM, 0);

    private bool StartXr()
    {
        XRInterface? xr = XRServer.FindInterface("OpenXR");
        if (xr == null || !xr.IsInitialized()) return false;
        GetViewport().UseXR = true;
        if (!Immersive)
        {
            foreach (Variant m in xr.GetSupportedEnvironmentBlendModes())
            {
                if ((XRInterface.EnvironmentBlendModeEnum)(int)m != XRInterface.EnvironmentBlendModeEnum.AlphaBlend) continue;
                xr.EnvironmentBlendMode = XRInterface.EnvironmentBlendModeEnum.AlphaBlend;
                GetViewport().TransparentBg = true;
            }
        }
        return true;
    }

    private void BuildWorld(bool xr)
    {
        // Passthrough shows the room only on a headset; on a desktop the mixed-reality version gets the sky and floor too.
        bool drawRoom = Immersive || !xr;
        var env = new Godot.Environment
        {
            BackgroundMode = drawRoom ? Godot.Environment.BGMode.Color : Godot.Environment.BGMode.ClearColor,
            BackgroundColor = new Color(0.55f, 0.68f, 0.82f),
            AmbientLightSource = Godot.Environment.AmbientSource.Color,
            AmbientLightColor = new Color(0.6f, 0.62f, 0.68f),
            AmbientLightEnergy = 0.6f,
            TonemapMode = Godot.Environment.ToneMapper.Filmic,
        };
        AddChild(new WorldEnvironment { Environment = env });
        AddChild(new DirectionalLight3D { RotationDegrees = new Vector3(-55, -30, 0), ShadowEnabled = true, LightEnergy = 1.1f });

        // The floor collides everywhere; with passthrough the real floor is seen instead of it.
        var floor = new StaticBody3D { Name = "Floor" };
        floor.AddChild(new CollisionShape3D { Shape = new BoxShape3D { Size = new Vector3(20, 0.2f, 20) }, Position = new Vector3(0, -0.1f, 0) });
        if (drawRoom)
            floor.AddChild(new MeshInstance3D
            {
                Mesh = new PlaneMesh { Size = new Vector2(20, 20) },
                MaterialOverride = new StandardMaterial3D { AlbedoColor = new Color(0.32f, 0.36f, 0.3f), Roughness = 0.9f },
            });
        AddChild(floor);

        Color[] colors = { new(0.3f, 0.8f, 0.5f), new(0.95f, 0.55f, 0.2f), new(0.8f, 0.3f, 0.85f) };
        for (int i = 0; i < RingLayout.Length; i++)
        {
            var (centre, radius, points) = RingLayout[i];
            var ring = new MeshInstance3D
            {
                Name = $"Ring{points}",
                Mesh = new TorusMesh { InnerRadius = radius - 0.035f, OuterRadius = radius, Rings = 48, RingSegments = 12 },
                MaterialOverride = new StandardMaterial3D
                {
                    AlbedoColor = colors[i], Roughness = 0.4f, EmissionEnabled = true, Emission = colors[i], EmissionEnergyMultiplier = 0.35f,
                },
                Position = centre + new Vector3(0, 0.02f, 0),
            };
            AddChild(ring);
            var label = new Label3D
            {
                Text = points.ToString(), FontSize = 96, PixelSize = 0.002f, Billboard = BaseMaterial3D.BillboardModeEnum.Enabled,
                Position = centre + new Vector3(0, 0.25f, 0), Modulate = colors[i], OutlineSize = 12,
            };
            AddChild(label);
        }
    }

    private void BuildPlayer(bool xr)
    {
        var origin = new XROrigin3D { Name = "XROrigin3D" };
        AddChild(origin);
        // Without a runtime, a plain camera at the simulated head (an XR camera would have no projections to draw with).
        if (xr) origin.AddChild(new XRCamera3D { Name = "XRCamera3D", Current = true });
        else origin.AddChild(new Camera3D { Name = "Camera3D", Current = true, Transform = SimHead, Fov = 90 });
        Grips = (new HandGripTracker { Name = "LeftGrip", Left = true }, new HandGripTracker { Name = "RightGrip", Left = false });
        AddChild(Grips.Left);
        AddChild(Grips.Right);
        PackedScene pickupScene = GD.Load<PackedScene>("res://addons/godot-xr-tools/functions/function_pickup.tscn");
        void Add(string name, StringName tracker, bool isHand, HandGripTracker? grip)
        {
            var c = new XRController3D { Name = name, Tracker = tracker, Pose = isHand ? "default" : "grip" };
            origin.AddChild(c);
            Node3D pickup = pickupScene.Instantiate<Node3D>();
            // A bare hand grabs only what it pinches; a controller keeps XR Tools' reach.
            if (isHand)
            {
                pickup.Set("grab_distance", 0.08f);
                pickup.Set("ranged_enable", false);
            }
            c.AddChild(pickup);
            pickup.Connect("has_picked_up", Callable.From((Node3D what) => OnPicked(c, isHand, what)));
            pickup.Connect("has_dropped", Callable.From(() => Feedback.Pulse(c, isHand, XrCue.Release, 0.3, 0.03)));
            grabbers.Add((c, pickup, isHand, grip));
        }
        Add("LeftHand", Grips.Left.TrackerName, true, Grips.Left);
        Add("RightHand", Grips.Right.TrackerName, true, Grips.Right);
        Add("LeftController", "left_hand", false, null);
        Add("RightController", "right_hand", false, null);
        Feedback = new Feedback { Name = "Feedback" };
        AddChild(Feedback);
        // A small marker at each hand's pinch point, so simulated (and tracked) hands can be seen.
        for (int i = 0; i < 2; i++)
        {
            handMarkers[i] = new MeshInstance3D
            {
                Name = i == 0 ? "LeftHandMarker" : "RightHandMarker", TopLevel = true, Visible = false,
                Mesh = new SphereMesh { Radius = 0.012f, Height = 0.024f },
                MaterialOverride = new StandardMaterial3D { AlbedoColor = new Color(0.95f, 0.95f, 1f), EmissionEnabled = true, Emission = new Color(0.5f, 0.6f, 0.9f) },
            };
            AddChild(handMarkers[i]);
        }
    }

    private void RegisterActions()
    {
        Actions.Register(new XrAction("round.new", XrUiConfirm.Confirm, _ => NewRound()));
        Actions.Register(new XrAction("bag.toggle", XrUiConfirm.None, _ => Bag.Visible = !Bag.Visible));
        Actions.Register(new XrAction("balls.recall", XrUiConfirm.None, _ => Recall()));
        Actions.Register(new XrAction("sound.toggle", XrUiConfirm.None, _ => Hud.Sounds = Feedback.Sounds = !Feedback.Sounds));
    }

    private void UpdateHud()
    {
        hudData.Set("score", Rules.Score.ToString());
        hudData.Set("balls", Rules.BagTotal.ToString());
    }

    private void SpawnBall(BallKind kind, Vector3 at)
    {
        RigidBody3D ball = GD.Load<PackedScene>(BallScene).Instantiate<RigidBody3D>();
        ball.Name = $"Ball{kind}{balls.Count}";
        ball.Mass = kind switch { BallKind.Red => 0.1f, BallKind.Gold => 0.25f, _ => 0.15f };
        ball.SetMeta("kind", (int)kind);
        // It waits in the air where the hand let go, frozen, until a hand or controller picks it up.
        ball.Freeze = true;
        ball.GetNode<MeshInstance3D>("Mesh").MaterialOverride = new StandardMaterial3D
        {
            AlbedoColor = Bag.ColorOf(kind), Roughness = 0.35f, Metallic = kind == BallKind.Gold ? 0.6f : 0f,
        };
        AddChild(ball);
        ball.GlobalPosition = at;
        balls.Add(ball);
    }

    private void OnPicked(XRController3D by, bool isHand, Node3D what)
    {
        Feedback.Pulse(by, isHand, XrCue.Press);
        what.SetMeta("thrower", by.GetPath());
        what.SetMeta("thrower_hand", isHand);
        what.SetMeta("landed", false);
    }

    private void CheckLandings()
    {
        foreach (RigidBody3D b in balls)
        {
            if (b.Freeze || !b.HasMeta("thrower") || b.GetMeta("landed").AsBool()) continue;
            // Landed: where it first touches the floor (a ball radius is 0.04 m).
            if (b.GlobalPosition.Y > 0.07f) continue;
            b.SetMeta("landed", true);
            var kind = (BallKind)b.GetMeta("kind").AsInt32();
            int ring = RingAt(b.GlobalPosition);
            int points = ring == 0 ? 0 : Rules.Landed(kind, ring);
            if (ring > 0 && GetNodeOrNull<XRController3D>(b.GetMeta("thrower").AsNodePath()) is { } c)
                Feedback.Pulse(c, b.GetMeta("thrower_hand").AsBool(), XrCue.Confirm, 0.8, 0.12);
            Landed?.Invoke(kind, ring, points);
        }
    }

    private void Recall()
    {
        for (int i = balls.Count - 1; i >= 0; i--)
        {
            RigidBody3D b = balls[i];
            if (b.Call("is_picked_up").AsBool()) continue;
            Rules.PutBack((BallKind)b.GetMeta("kind").AsInt32());
            balls.RemoveAt(i);
            b.QueueFree();
        }
    }

    private void NewRound()
    {
        foreach (RigidBody3D b in balls)
        {
            if (b.Call("is_picked_up").AsBool()) b.Call("drop");
            b.QueueFree();
        }
        balls.Clear();
        Rules.NewRound();
    }
}
