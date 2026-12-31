// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Arcade;

/// <summary>
/// Target toss: take a ball out of the bag, throw it into one of three rings on the floor. The near ring scores 1, the
/// others 2 and 3; gold balls score double. The left palm turned up (or the left controller's Y button) opens the
/// radial menu (actions that need no confirmation); the HUD is a UI description shown by the toolkit's
/// <see cref="XrUiHost"/> under the <c>MixedRealityGame@1</c> rule profile (<see cref="Immersive"/>: <c>ImmersiveVR@1</c>). Grabbing and throwing are Godot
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

    /// <summary>
    /// The desktop window without an OpenXR runtime, as a device: its camera covers <see cref="SimFovDeg"/> degrees in
    /// 720 or so pixels, about 8 pixels a degree where a headset has 20 or more, so the HUD's text is scaled up
    /// (<c>fontScale</c>) to stay readable there. The validator, the pre-display check and the placement all use it.
    /// </summary>
    public static readonly DeviceProfile DesktopPreview = new DeviceProfile.Builder("desktop-preview")
        .FovVDeg(new Sourced<double>(SimFovDeg, Source.Assumed, "the simulated head's camera"))
        .FontScale(new Sourced<double>(DesktopFontScale, Source.Assumed, "about 8 pixels a degree in a 720 p window"))
        .Build();

    /// <summary>Where the bag is: low, at the left hand's side.</summary>
    public static readonly Vector3 BagPosition = new(-0.34f, 1.05f, -0.3f);

    /// <summary>The simulated head's vertical field of view, degrees.</summary>
    public const float SimFovDeg = 90f;

    /// <summary>How much larger the HUD's text is in the desktop window than on a headset.</summary>
    public const double DesktopFontScale = 1.75;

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
    private bool palmWasUp, menuButtonWasDown, triggerWasDown, menuByPalm;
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

    /// <summary>The radial menu (the plugin's game kit).</summary>
    public XrRadialMenu Menu { get; private set; } = null!;

    /// <summary>The inventory.</summary>
    public Bag Bag { get; private set; } = null!;

    /// <summary>Haptics and hand cues (the plugin's game kit).</summary>
    public XrFeedback Feedback { get; private set; } = null!;

    /// <summary>The HUD.</summary>
    public XrUiHost Hud { get; private set; } = null!;

    /// <summary>
    /// The HUD's pre-display check. The rings are the scene's entities, so the toolkit's rough cover check reports a HUD
    /// card that may cover one (<c>probe.cover</c>, a warning; the HUD is still shown).
    /// </summary>
    public XrUiPreDisplayCheck HudCheck { get; private set; } = null!;

    // The scene the HUD is checked against: taken on the main thread when the HUD is submitted, read by the check's worker.
    private volatile XrUiProbeScene? hudScene;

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
        // Passthrough (AlphaBlend, else Additive) unless immersive; pause while the system UI has the focus or the app is
        // in the background.
        bool xr = XrSession.Start(GetViewport(), new XrSessionOptions(PreferPassthrough: !Immersive));
        XrSession.Paused += OnSessionPaused;
        XrSession.Resumed += OnSessionResumed;
#if DEBUG
        // Debug builds: adb keys 0 (missing glyphs), 7 and 8 (render scale); see XrDeviceCheck.
        AddChild(new XrDeviceCheck { Name = "DeviceCheck" });
#endif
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

        LimitsResult limits = LayoutLimits.Of(Profile, xr ? XrDeviceProfiles.Current : DesktopPreview);
        Limits = limits is LimitsResult.Ok ok ? ok.Limits : null;
        if (Limits == null) GD.PushWarning($"arcade: {Profile.Name} does not fit this device: {limits}");

        Menu = new XrRadialMenu { Name = "RadialMenu" };
        AddChild(Menu);
        Menu.Setup(Actions, Limits, new[]
        {
            new RadialEntry("bag.toggle", "Bag"),
            new RadialEntry("balls.recall", "Recall"),
            new RadialEntry("sound.toggle", "Sound"),
        });

        Bag = new Bag { Name = "Bag" };
        AddChild(Bag);
        Bag.Setup(Rules, new[] { Grips.Left, Grips.Right });
        // Held low at the left hand's side, facing the head: out of the way of the rings.
        Bag.GlobalTransform = new Transform3D(Basis.Identity, BagPosition)
            .LookingAt(BagPosition - (SimHead.Origin - BagPosition).Normalized(), Vector3.Up);
        Bag.ItemOut += SpawnBall;

        Hud = new XrUiHost { Name = "Hud" };
        AddChild(Hud);
        Rules.Changed += UpdateHud;
        UpdateHud();
        // The HUD is placed from the head once, when it is shown: wait for the head tracker's first pose.
        if (Limits != null)
        {
            HudCheck = new XrUiPreDisplayCheck(audit: false, probe: new XrUiProbeConfig { Scene = () => hudScene });
            Hud.Configure(Actions, hudData, Limits, HudCheck.Check);
            hudPending = new TaskCompletionSource<bool>();
            HudShown = hudPending.Task;
        }
    }

    private TaskCompletionSource<bool>? hudPending;

    private async void SubmitHud(TaskCompletionSource<bool> done)
    {
        hudScene = HudScene();
        done.SetResult(await Hud.Submit(FileAccess.GetFileAsString(HudPath)));
    }

    /// <summary>
    /// The head pose the HUD is placed from and the rings as entities (a flat box round each), in the HUD's parent's
    /// space, as the host places the HUD.
    /// </summary>
    private XrUiProbeScene? HudScene()
    {
        if (XrHandSource.Shared.Head is not Geometry.Pose3 h) return null;
        Transform3D space = GlobalTransform.AffineInverse();
        var rings = new Dictionary<string, Entity.EntityFix>(StringComparer.Ordinal);
        foreach (var (centre, radius, points) in RingLayout)
        {
            rings[$"ring-{points}"] = new Entity.EntityFix(new Geometry.Pose3((centre + new Vector3(0, RingHeightM / 2, 0)).ToXr(), Geometry.Quat.Identity),
                new Geometry.Vec3(2 * radius, RingHeightM, 2 * radius), Entity.FixConfidence.Locked, 0L);
        }
        return new XrUiProbeScene((space * h.ToGodot()).ToXr(), rings);
    }

    /// <summary>The height of a ring's box for the cover check, metres: the torus and a little room.</summary>
    private const float RingHeightM = 0.06f;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (hudPending != null && XrHandSource.Shared.Head != null)
        {
            SubmitHud(hudPending);
            hudPending = null;
        }
        // Bare hands: the left palm up opens the menu beside it, on its outer side; the palm turned down closes it.
        PalmUpState palm = palmUp.Update(XrHandSource.Shared);
        if (palm.Shown && !palmWasUp && !Menu.IsOpen && palm.Palm is { } p)
        {
            Menu.Open(MenuCentre(p.Position.ToGodot(), HeadPosition()), HeadPosition());
            menuByPalm = true;
        }
        else if (!palm.Shown && palmWasUp && menuByPalm && Menu.IsOpen) Menu.Close();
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
                    else
                    {
                        Menu.Open(MenuCentre(g.Controller.GlobalPosition, HeadPosition()), HeadPosition());
                        menuByPalm = false;
                    }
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
                    Menu.Trigger(trigger);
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

    /// <summary>How far the radial menu's centre is from the left hand, outwards and up, metres.</summary>
    public static readonly Vector2 MenuOffsetM = new(0.12f, 0.16f);

    /// <summary>
    /// Where the radial menu opens for a left hand at <paramref name="hand"/>: beside it on the outer side (away from the
    /// line of sight, seen from <paramref name="eye"/>) and above it, so it stands beside the hand, not between the eye and
    /// the rings, and no entry is within reach of the fingers of the hand that summoned it.
    /// </summary>
    public static Vector3 MenuCentre(Vector3 hand, Vector3 eye)
    {
        Vector3 ahead = (hand - eye) with { Y = 0 };
        Vector3 right = ahead.LengthSquared() > 1e-6f ? ahead.Cross(Vector3.Up).Normalized() : Vector3.Right;
        return hand - right * MenuOffsetM.X + Vector3.Up * MenuOffsetM.Y;
    }

    private Vector3 HeadPosition() =>
        XrHandSource.Shared.Head is { } h ? h.Position.ToGodot() : new Vector3(0, SimHeadHeightM, 0);

    /// <inheritdoc />
    public override void _ExitTree()
    {
        XrSession.Paused -= OnSessionPaused;
        XrSession.Resumed -= OnSessionResumed;
    }

    private void OnSessionPaused() => GetTree().Paused = true;

    private void OnSessionResumed() => GetTree().Paused = false;

    /// <summary>The colour of each ring, near to far.</summary>
    public static readonly Color[] RingColors = { new(0.3f, 0.8f, 0.5f), new(0.95f, 0.55f, 0.2f), new(0.8f, 0.3f, 0.85f) };

    /// <summary>How high above a ring's far rim its number stands, metres.</summary>
    public const float LabelLiftM = 0.12f;

    /// <summary>The rings' numbers, near to far.</summary>
    public IReadOnlyList<Label3D> RingLabels => ringLabels;

    /// <summary>The hit effects playing now (a ripple and the points rising over the ring).</summary>
    public int HitEffects { get; private set; }

    private readonly List<MeshInstance3D> rings = new();
    private readonly List<Label3D> ringLabels = new();

    private void BuildWorld(bool xr)
    {
        // Passthrough shows the room only on a headset; on a desktop the mixed-reality version gets the sky and floor too.
        // With passthrough the background stays clear: no sky, no fog, no floor.
        bool drawRoom = Immersive || !XrSession.Passthrough;
        var env = new Godot.Environment
        {
            BackgroundMode = drawRoom ? Godot.Environment.BGMode.Sky : Godot.Environment.BGMode.ClearColor,
            AmbientLightSource = drawRoom ? Godot.Environment.AmbientSource.Sky : Godot.Environment.AmbientSource.Color,
            AmbientLightColor = new Color(0.6f, 0.62f, 0.68f),
            AmbientLightEnergy = drawRoom ? 0.8f : 0.6f,
            ReflectedLightSource = Godot.Environment.ReflectionSource.Disabled,
            TonemapMode = Godot.Environment.ToneMapper.Filmic,
        };
        if (drawRoom)
        {
            // A procedural sky, computed once (small radiance map), and a light distance fog that hides the floor's edge.
            env.Sky = new Sky
            {
                RadianceSize = Sky.RadianceSizeEnum.Size64,
                SkyMaterial = new ProceduralSkyMaterial
                {
                    SkyTopColor = new Color(0.32f, 0.52f, 0.78f), SkyHorizonColor = new Color(0.72f, 0.8f, 0.86f),
                    GroundBottomColor = new Color(0.72f, 0.8f, 0.86f), GroundHorizonColor = new Color(0.72f, 0.8f, 0.86f),
                    SunAngleMax = 20f,
                },
            };
            // Depth fog from 8 m: the rings stay clear, the floor fades into the horizon.
            env.FogEnabled = true;
            env.FogMode = Godot.Environment.FogModeEnum.Depth;
            env.FogDepthBegin = 8f;
            env.FogDepthEnd = 35f;
            env.FogLightColor = new Color(0.72f, 0.8f, 0.86f);
            env.FogSkyAffect = 0f;
        }
        AddChild(new WorldEnvironment { Environment = env });
        // The one light, and the only one that casts shadows: a short orthogonal shadow map, softened, so the balls and
        // rings get soft contact shadows at little cost.
        AddChild(new DirectionalLight3D
        {
            RotationDegrees = new Vector3(-55, -30, 0), LightEnergy = 1.1f, LightColor = new Color(1f, 0.97f, 0.9f),
            ShadowEnabled = true, ShadowBlur = 1.5f,
            DirectionalShadowMode = DirectionalLight3D.ShadowMode.Orthogonal, DirectionalShadowMaxDistance = 6f,
        });

        // The floor collides everywhere; with passthrough the real floor is seen instead of it.
        var floor = new StaticBody3D { Name = "Floor" };
        floor.AddChild(new CollisionShape3D { Shape = new BoxShape3D { Size = new Vector3(20, 0.2f, 20) }, Position = new Vector3(0, -0.1f, 0) });
        if (drawRoom)
            floor.AddChild(new MeshInstance3D
            {
                Mesh = new PlaneMesh { Size = new Vector2(80, 80) },
                MaterialOverride = new ShaderMaterial { Shader = GD.Load<Shader>("res://game/ground.gdshader") },
            });
        AddChild(floor);

        for (int i = 0; i < RingLayout.Length; i++)
        {
            var (centre, radius, points) = RingLayout[i];
            Color color = RingColors[i];
            var ring = new MeshInstance3D
            {
                Name = $"Ring{points}",
                Mesh = new TorusMesh { InnerRadius = radius - 0.035f, OuterRadius = radius, Rings = 48, RingSegments = 12 },
                MaterialOverride = new StandardMaterial3D
                {
                    AlbedoColor = color, Roughness = 0.4f, EmissionEnabled = true, Emission = color, EmissionEnergyMultiplier = 0.35f,
                },
                Position = centre + new Vector3(0, 0.02f, 0),
            };
            AddChild(ring);
            rings.Add(ring);
            // A faint disc inside the ring, so the target reads on any floor (also on the real one, with passthrough).
            AddChild(new MeshInstance3D
            {
                Name = $"Face{points}",
                Mesh = new CylinderMesh { TopRadius = radius - 0.03f, BottomRadius = radius - 0.03f, Height = 0.004f, RadialSegments = 48, Rings = 1 },
                MaterialOverride = new StandardMaterial3D
                {
                    AlbedoColor = color with { A = 0.22f }, Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
                    ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded,
                },
                CastShadow = GeometryInstance3D.ShadowCastingSetting.Off,
                Position = centre + new Vector3(0, 0.004f, 0),
            });
            // The number stands above the ring's far rim, so from the player it is above the ring, never on it.
            var label = new Label3D
            {
                Name = $"Label{points}", Text = points.ToString(), FontSize = 96, PixelSize = 0.0025f,
                Billboard = BaseMaterial3D.BillboardModeEnum.Enabled, Position = LabelPosition(i),
                Modulate = color.Lightened(0.25f), OutlineModulate = new Color(0.08f, 0.1f, 0.12f), OutlineSize = 18,
                VerticalAlignment = VerticalAlignment.Bottom,
            };
            AddChild(label);
            ringLabels.Add(label);
        }
    }

    /// <summary>Where ring <paramref name="i"/>'s number stands: <see cref="LabelLiftM"/> above its far rim (its bottom edge there).</summary>
    public static Vector3 LabelPosition(int i) => RingLayout[i].Centre + new Vector3(0, LabelLiftM, -RingLayout[i].RadiusM);

    /// <summary>A gentle hit effect on ring <paramref name="ring"/> (1 to 3): the ring glows, a ripple spreads, the points rise.</summary>
    private void PlayHit(int ring, int points)
    {
        int i = Array.FindIndex(RingLayout, r => r.Points == ring);
        if (i < 0) return;
        Color color = RingColors[i];
        var (centre, radius, _) = RingLayout[i];
        HitEffects++;
        var glow = (StandardMaterial3D)rings[i].MaterialOverride;
        Tween t = CreateTween().SetParallel();
        t.TweenMethod(Callable.From((float e) => glow.EmissionEnergyMultiplier = e), 1.6f, 0.35f, 0.7);

        var rippleMaterial = new StandardMaterial3D
        {
            AlbedoColor = color, ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded,
            Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
        };
        var ripple = new MeshInstance3D
        {
            Name = "HitRipple", Mesh = new TorusMesh { InnerRadius = radius - 0.012f, OuterRadius = radius, Rings = 48, RingSegments = 6 },
            MaterialOverride = rippleMaterial, CastShadow = GeometryInstance3D.ShadowCastingSetting.Off,
            Position = centre + new Vector3(0, 0.03f, 0),
        };
        AddChild(ripple);
        t.TweenProperty(ripple, "scale", new Vector3(1.5f, 1f, 1.5f), 0.7).SetEase(Tween.EaseType.Out).SetTrans(Tween.TransitionType.Cubic);
        t.TweenProperty(rippleMaterial, "albedo_color:a", 0f, 0.7);

        var plus = new Label3D
        {
            Name = "HitPoints", Text = $"+{points}", FontSize = 72, PixelSize = 0.0025f, Billboard = BaseMaterial3D.BillboardModeEnum.Enabled,
            Modulate = Colors.White, OutlineModulate = color.Darkened(0.4f), OutlineSize = 14, Position = centre + new Vector3(0, 0.15f, 0),
        };
        AddChild(plus);
        t.TweenProperty(plus, "position:y", 0.45f, 0.9).SetEase(Tween.EaseType.Out);
        t.TweenProperty(plus, "modulate:a", 0f, 0.4).SetDelay(0.5);
        t.TweenProperty(plus, "outline_modulate:a", 0f, 0.4).SetDelay(0.5);
        t.Chain().TweenCallback(Callable.From(() =>
        {
            ripple.QueueFree();
            plus.QueueFree();
            HitEffects--;
        }));
    }

    private void BuildPlayer(bool xr)
    {
        var origin = new XROrigin3D { Name = "XROrigin3D" };
        AddChild(origin);
        // Without a runtime, a plain camera at the simulated head (an XR camera would have no projections to draw with).
        if (xr) origin.AddChild(new XRCamera3D { Name = "XRCamera3D", Current = true });
        else origin.AddChild(new Camera3D { Name = "Camera3D", Current = true, Transform = SimHead, Fov = SimFovDeg });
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
            pickup.Connect("has_dropped", Callable.From(() => Pulse(c, isHand, XrCue.Release, 0.3, 0.03)));
            grabbers.Add((c, pickup, isHand, grip));
        }
        Add("LeftHand", Grips.Left.TrackerName, true, Grips.Left);
        Add("RightHand", Grips.Right.TrackerName, true, Grips.Right);
        Add("LeftController", "left_hand", false, null);
        Add("RightController", "right_hand", false, null);
        Feedback = new XrFeedback { Name = "Feedback" };
        AddChild(Feedback);
        // A small marker at each hand's pinch point, so simulated (and tracked) hands can be seen.
        for (int i = 0; i < 2; i++)
        {
            handMarkers[i] = new MeshInstance3D
            {
                Name = i == 0 ? "LeftHandMarker" : "RightHandMarker", TopLevel = true, Visible = false,
                CastShadow = GeometryInstance3D.ShadowCastingSetting.Off,
                Mesh = new SphereMesh { Radius = 0.012f, Height = 0.024f },
                MaterialOverride = new StandardMaterial3D { AlbedoColor = new Color(0.95f, 0.95f, 1f), EmissionEnabled = true, Emission = new Color(0.5f, 0.6f, 0.9f) },
            };
            AddChild(handMarkers[i]);
        }
    }

    private void RegisterActions()
    {
        Actions.Register(new XrAction("round.new", XrUiConfirm.Confirm, "Reset score", _ => NewRound()));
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

    /// <summary>
    /// A short pulse for a hand or controller node: a vibration for a controller, <paramref name="cue"/> at the hand
    /// for a bare hand.
    /// </summary>
    public void Pulse(XRController3D node, bool isHand, XrCue cue, double amplitude = 0.5, double durationS = 0.06) =>
        Feedback.Pulse(isHand ? XrFeedbackTarget.Hand(node.GlobalPosition) : XrFeedbackTarget.Controller(node),
            XrSynth.CueStream(cue), amplitude, durationS);

    private void OnPicked(XRController3D by, bool isHand, Node3D what)
    {
        Pulse(by, isHand, XrCue.Press);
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
                Pulse(c, b.GetMeta("thrower_hand").AsBool(), XrCue.Confirm, 0.8, 0.12);
            if (ring > 0) PlayHit(ring, points);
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
